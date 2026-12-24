package org.openl.rules.openapi;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.models.RefFormat;
import io.swagger.v3.parser.util.ClasspathHelper;
import io.swagger.v3.parser.util.DeserializationUtils;
import io.swagger.v3.parser.util.RefUtils;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Checks what an OpenAPI file of a project refers to, before the file is read.
 *
 * <p>The parser follows every {@code $ref} of a file. A reference to a remote address makes the server send a
 * request there, and a reference to a local file makes the server read that file. The author of the OpenAPI file
 * chooses both, so both are limited here.
 *
 * <p>A reference to a remote address is refused unless its host is in the {@value #ALLOWED_HOSTS_PROPERTY}
 * setting. A reference to a local file is refused unless the file belongs to the project: an absolute path, a
 * {@code file:} address and a path that leaves the project folder are never followed. References inside the
 * document are not limited. The files of the project that the OpenAPI file refers to are checked the same way.
 *
 * <p>The path of a reference is read the way the parser reads it. For OpenAPI 3.0 the path is taken as it is
 * written, up to the first {@code #/}, and it must lead to a file that exists: a reference to a missing file is
 * refused. For OpenAPI 3.1 the reference is an address, and a path with a percent-encoded character is refused. A
 * file in an archive refers to no other file, and the archive itself must be a local file: an archive at a remote
 * address is never read.
 *
 * <p>Every {@code $ref} key with a text value is checked, the ones inside an example or a default value as well.
 * The values of the {@code mapping} of a {@code discriminator} are checked as references too.
 *
 * <p>A file of an allowed host is not checked here: the host is trusted with what its files refer to and with where
 * it redirects a request. For OpenAPI 3.1 the parser still refuses a host that is not allowed when such a file
 * refers to it.
 *
 * @author Yury Molchan
 */
@NullMarked
public final class OpenApiReferenceGuard {

    /** The setting that lists the hosts a reference may lead to, separated by commas. Empty by default. */
    public static final String ALLOWED_HOSTS_PROPERTY = "openapi.ref.allowed.hosts";

    private static final String REF = "$ref";
    private static final String ID = "$id";
    private static final String DISCRIMINATOR = "discriminator";
    private static final String MAPPING = "mapping";
    private static final Pattern LOCAL_ARCHIVE = Pattern.compile("^jar:(file|nested):", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOST = Pattern.compile("[a-z0-9]([a-z0-9.-]*[a-z0-9])?");

    private static final AtomicReference<Set<String>> ALLOWED_HOSTS =
            new AtomicReference<>(hostsOf(System.getProperty(ALLOWED_HOSTS_PROPERTY)));

    private final Set<String> hosts = ALLOWED_HOSTS.get();
    private final Set<String> scanned = new HashSet<>();
    private final @Nullable Path project;
    private boolean oas31;

    private OpenApiReferenceGuard(@Nullable Path project) {
        this.project = project == null ? null : realPathOf(project);
    }

    /**
     * Sets the hosts a reference of an OpenAPI file may lead to.
     *
     * <p>Until it is called, the hosts are taken from the system property of the same name.
     *
     * @param hosts host names or IPv4 addresses separated by commas, without a scheme and a port; an entry of
     *              another form is ignored
     */
    public static void setAllowedHosts(@Nullable String hosts) {
        ALLOWED_HOSTS.set(hostsOf(hosts));
    }

    /**
     * Checks the references of an OpenAPI file and gives the options to read it with.
     *
     * <p>The options resolve the references and pass the allowed hosts to the parser.
     *
     * @param location      the file, as it is passed to the parser
     * @param projectFolder the folder of the project the file belongs to, or {@code null} for a file that stands
     *                      alone: such a file may refer to nothing but itself and the allowed hosts
     * @throws RefusedReferenceException if the file, or a file of the project it refers to, holds a reference
     *                                   that is refused
     */
    public static ParseOptions parseOptions(String location, @Nullable Path projectFolder) {
        var guard = new OpenApiReferenceGuard(projectFolder);
        guard.scan(location.replace('\\', '/'), true);
        var options = new ParseOptions();
        options.setResolve(true);
        options.setRemoteRefAllowList(List.copyOf(guard.hosts));
        options.setRemoteRefBlockList(List.of("*"));
        // The parser checks the addresses by itself, the ones a remote file refers to as well, for OpenAPI 3.1 only:
        // for 3.0 that check refuses every reference to a file, the files of the project too.
        options.setSafelyResolveURL(guard.oas31);
        return options;
    }

    private static Set<String> hostsOf(@Nullable String hosts) {
        if (hosts == null) {
            return Set.of();
        }
        return Arrays.stream(hosts.split(","))
                .map(host -> host.trim().toLowerCase(Locale.ROOT))
                .filter(host -> HOST.matcher(host).matches())
                .collect(Collectors.toUnmodifiableSet());
    }

    private void scan(String location, boolean root) {
        if (!scanned.add(location)) {
            return;
        }
        if (isArchive(location) && !LOCAL_ARCHIVE.matcher(location).find()) {
            throw new RefusedReferenceException(
                    "The OpenAPI file '%s' is refused: its archive is no local file.".formatted(location));
        }
        var file = fileOf(location);
        var content = contentOf(location, file);
        var tree = content == null ? null : treeOf(content, location);
        if (tree == null) {
            // No reference can be checked here: the parser's own reading decides what becomes of such a file.
            return;
        }
        if (root) {
            oas31 = tree.path("openapi").asText().startsWith("3.1");
        }
        var name = location.substring(location.lastIndexOf('/') + 1);
        var archive = file == null && isArchive(location);
        walk(tree, new Document(name, file == null ? null : realPathOf(file), archive), null);
    }

    // The three ways below repeat how the parser finds and reads a file, so that the same content is checked.

    private static boolean isArchive(String location) {
        return location.regionMatches(true, 0, "jar:", 0, 4);
    }

    private static @Nullable Path fileOf(String location) {
        var lowerCased = location.toLowerCase(Locale.ROOT);
        try {
            if (isArchive(location)) {
                return null;
            }
            var file = lowerCased.startsWith("file:") ? Path.of(URI.create(location)) : Path.of(location);
            return Files.exists(file) ? file : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static @Nullable String contentOf(String location, @Nullable Path file) {
        try {
            if (file != null) {
                return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            }
            if (isArchive(location)) {
                try (var content = URI.create(location).toURL().openStream()) {
                    return new String(content.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            return ClasspathHelper.loadFileFromClasspath(location);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static @Nullable JsonNode treeOf(String content, String location) {
        try {
            return DeserializationUtils
                    .deserializeIntoTree(content, location, new ParseOptions(), new SwaggerParseResult());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Checks every reference under a node.
     *
     * @param scope the address that the {@code $id} of the enclosing schemas give to the relative references, or
     *              {@code null} when there is none
     */
    private void walk(JsonNode node, Document document, @Nullable URI scope) {
        if (node.isArray()) {
            node.forEach(element -> walk(element, document, scope));
        }
        if (!node.isObject()) {
            return;
        }
        var id = node.get(ID);
        var inner = oas31 && id != null && id.isTextual() ? scopeOf(id.asText(), document, scope) : scope;
        for (var field : node.properties()) {
            var value = field.getValue();
            if (REF.equals(field.getKey()) && value.isTextual()) {
                check(value.asText(), document, inner);
            } else if (DISCRIMINATOR.equals(field.getKey())) {
                value.path(MAPPING).forEach(target -> checkMapped(target, document, inner));
            }
            walk(value, document, inner);
        }
    }

    private URI scopeOf(String id, Document document, @Nullable URI scope) {
        var uri = uriOf(id);
        if (uri == null) {
            throw outside(id, document);
        }
        if (isEncoded(id)) {
            throw unreadable(id, document);
        }
        var base = scope != null || document.file == null ? scope : document.file.toUri();
        return base == null ? uri : base.resolve(uri);
    }

    /**
     * A value of a discriminator mapping is followed as a reference.
     *
     * <p>OpenAPI 3.1 follows no value that reads as a schema name.
     */
    private void checkMapped(JsonNode target, Document document, @Nullable URI scope) {
        if (target.isTextual() && (!oas31 || RefUtils.computeRefFormat(target.asText()) != RefFormat.INTERNAL)) {
            check(target.asText(), document, scope);
        }
    }

    private void check(String ref, Document document, @Nullable URI scope) {
        // OpenAPI 3.0 cuts the path of the file off at the first "#/", OpenAPI 3.1 at the first "#".
        var cut = ref.indexOf(oas31 ? "#" : "#/");
        var target = cut < 0 ? ref : ref.substring(0, cut);
        if (target.isEmpty() || !oas31 && isName(ref)) {
            return;
        }
        var uri = uriOf(target);
        if (uri == null) {
            throw outside(ref, document);
        }
        if (uri.getScheme() != null) {
            checkRemote(uri, ref, document);
            return;
        }
        if (target.startsWith("/") || target.startsWith("\\")) {
            throw outside(ref, document);
        }
        var file = document.file;
        if (file == null) {
            throw document.archive ? archived(ref, document) : outside(ref, document);
        }
        if (!oas31) {
            checkWritten(file, target, ref, document);
            return;
        }
        // OpenAPI 3.1 decodes the path each time it reads the address, so an encoded path has no single meaning.
        if (isEncoded(target)) {
            throw unreadable(ref, document);
        }
        checkFile(file, uri.getPath(), ref, document, false);
        if (scope != null) {
            checkScoped(file, scope.resolve(uri), ref, document);
        }
    }

    /** A name of a component: OpenAPI 3.0 reads it as a reference inside the document. */
    private static boolean isName(String ref) {
        return ref.chars().noneMatch(c -> c == '#' || c == '.' || c == '/' || c == '\\' || c == ':');
    }

    /**
     * Checks a path the way OpenAPI 3.0 reads it: as it is written.
     *
     * <p>The file must exist. The parser looks for a file it does not find in other folders and in the class path.
     * It also joins a reference it takes for a name to the name of the file, so a path it reads that way is refused.
     */
    private void checkWritten(Path from, String path, String ref, Document document) {
        if (path.indexOf('#') >= 0 || path.indexOf('?') >= 0 || RefUtils.computeRefFormat(ref) != RefFormat.RELATIVE) {
            throw unreadable(ref, document);
        }
        checkFile(from, path, ref, document, true);
    }

    /** Whether an address holds an encoded character before its query and its fragment. */
    private static boolean isEncoded(String address) {
        return address.split("[?#]", 2)[0].contains("%");
    }

    /**
     * Reads a reference as an address.
     *
     * <p>A relative path with characters an address cannot hold, as a space, is still a path. Anything else that
     * does not read as an address has no meaning that can be checked.
     */
    private static @Nullable URI uriOf(String target) {
        try {
            return new URI(target);
        } catch (URISyntaxException e) {
            return target.contains(":") ? null : pathOnly(target.replace('\\', '/'));
        }
    }

    private static @Nullable URI pathOnly(String path) {
        try {
            return new URI(null, null, path, null);
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private void checkRemote(URI uri, String ref, Document document) {
        var scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw outside(ref, document);
        }
        var host = uri.getHost();
        if (host == null) {
            throw outside(ref, document);
        }
        if (!hosts.contains(host.toLowerCase(Locale.ROOT))) {
            throw new RefusedReferenceException(("The reference '%s' in '%s' is refused: the host '%s' is not allowed. "
                    + "To allow it, add the host to the '%s' setting.")
                    .formatted(ref, document.name, host, ALLOWED_HOSTS_PROPERTY));
        }
    }

    private void checkScoped(Path from, URI uri, String ref, Document document) {
        if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
            // The identifier and the reference hold no encoded character. A percent sign in the name of a folder is
            // the only one the parser can still decode into another path.
            if (uri.getRawPath().contains("%25")) {
                throw unreadable(ref, document);
            }
            checkFile(from, uri.getPath(), ref, document, false);
        } else {
            checkRemote(uri, ref, document);
        }
    }

    /**
     * Checks the file a path leads to from another file: the path is relative to the folder of that file.
     *
     * @param required whether a path that leads to no file is refused
     */
    private void checkFile(Path from, String path, String ref, Document document, boolean required) {
        Path file;
        try {
            file = realPathOf(from.resolveSibling(path));
        } catch (InvalidPathException e) {
            throw outside(ref, document);
        }
        if (project == null || !file.startsWith(project)) {
            throw outside(ref, document);
        }
        if (Files.isRegularFile(file)) {
            scan(file.toString().replace('\\', '/'), false);
        } else if (required) {
            throw unreadable(ref, document);
        }
    }

    private static RefusedReferenceException unreadable(String ref, Document document) {
        return refused(ref, document, "it leads to no file of the project");
    }

    private static RefusedReferenceException archived(String ref, Document document) {
        return refused(ref, document, "a file in an archive refers to no other file");
    }

    private static RefusedReferenceException outside(String ref, Document document) {
        return refused(ref, document, "it leads outside the project");
    }

    private static RefusedReferenceException refused(String ref, Document document, String reason) {
        return new RefusedReferenceException(
                "The reference '%s' in '%s' is refused: %s.".formatted(ref, document.name, reason));
    }

    private static Path realPathOf(Path path) {
        var normalized = path.toAbsolutePath().normalize();
        try {
            return normalized.toRealPath();
        } catch (IOException e) {
            return normalized;
        }
    }

    /**
     * A file under check.
     *
     * @param name    the name the messages call the file
     * @param file    the file itself, or {@code null} when it is not a file on a disk
     * @param archive whether the file is in an archive
     */
    private record Document(String name, @Nullable Path file, boolean archive) {
    }
}
