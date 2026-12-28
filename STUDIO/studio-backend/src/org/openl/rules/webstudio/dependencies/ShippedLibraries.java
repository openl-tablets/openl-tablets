package org.openl.rules.webstudio.dependencies;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.aether.artifact.Artifact;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.util.ResourceUtils;

import org.openl.util.ZipUtils;

/**
 * The libraries that OpenL Studio ships.
 *
 * <p>A project reads such a library from OpenL Studio. OpenL Studio does not download it from the Maven repository.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
@Slf4j
final class ShippedLibraries {

    private static final String JAR = ".jar";
    private static final ClassLoader CLASS_LOADER = ShippedLibraries.class.getClassLoader();
    /** The jars of OpenL Studio, by the name of the artifact. OpenL Studio reads this list one time. */
    private static final Map<String, List<Path>> JARS = jars();
    /** The answers for the libraries that OpenL Studio already checked, by group and artifact. */
    private static final Map<String, Boolean> SHIPPED = new ConcurrentHashMap<>();

    /**
     * Whether OpenL Studio ships the library, in any version.
     *
     * <p>Most jars hold a Maven descriptor, which gives the group and the artifact.
     *
     * <p>Some jars have no descriptor, such as the jars of Spring. The name of such a jar must be
     * {@code artifactId-version.jar}, and the jar must hold classes of the group.
     */
    static boolean contains(Artifact artifact) {
        var groupId = artifact.getGroupId();
        var artifactId = artifact.getArtifactId();
        return SHIPPED.computeIfAbsent(groupId + "/" + artifactId,
                library -> CLASS_LOADER.getResource("META-INF/maven/%s/pom.properties".formatted(library)) != null
                        || JARS.getOrDefault(artifactId, List.of())
                        .stream()
                        .anyMatch(jar -> holdsClassesOf(jar, groupId)));
    }

    /**
     * Whether the jar holds a file in the package of the group.
     *
     * <p>Jars of different groups can have the same name, such as the {@code utils} of the AWS SDK.
     *
     * <p>The package of the first two names of the group is also sufficient. The classes of some groups, such as
     * {@code org.springframework.boot}, are in the package of the company.
     */
    static boolean holdsClassesOf(Path jar, String groupId) {
        var names = groupId.split("\\.");
        var packages = names.length > 2
                ? List.of(groupId.replace('.', '/') + "/", names[0] + "/" + names[1] + "/")
                : List.of(groupId.replace('.', '/') + "/");
        return ZipUtils.contains(jar.toFile(), name -> packages.stream().anyMatch(name::startsWith));
    }

    /**
     * The name of the artifact in the name of a jar, such as {@code artifactId-version.jar}. It ends at the first
     * {@code -} that comes before a digit.
     *
     * <p>The result is {@code null} if the name of the jar does not end with {@code .jar} or has no version.
     */
    static @Nullable String artifactOf(String jarName) {
        if (jarName.endsWith(JAR)) {
            var versionEnd = jarName.length() - JAR.length();
            for (var dash = jarName.indexOf('-', 1); dash >= 0 && dash + 1 < versionEnd;
                    dash = jarName.indexOf('-', dash + 1)) {
                var next = jarName.charAt(dash + 1);
                if (next >= '0' && next <= '9') {
                    return jarName.substring(0, dash);
                }
            }
        }
        return null;
    }

    private static Map<String, List<Path>> jars() {
        try {
            var resolver = new PathMatchingResourcePatternResolver(CLASS_LOADER);
            // The cache keeps the jars open after the application stops
            resolver.setUseCaches(false);
            // The prefix without a path finds the root of each folder and each jar of the classpath
            var roots = resolver.getResources(ResourcePatternResolver.CLASSPATH_ALL_URL_PREFIX);
            return Arrays.stream(roots)
                    .map(ShippedLibraries::jarOf)
                    .filter(jar -> jar != null && artifactOf(jar.getFileName().toString()) != null)
                    .collect(Collectors.groupingBy(jar -> artifactOf(jar.getFileName().toString())));
        } catch (IOException e) {
            log.warn("Cannot read the list of the jars of OpenL Studio.", e);
            return Map.of();
        }
    }

    /** The jar with this root of the classpath, or {@code null} for a folder and for a jar that is not a file. */
    private static @Nullable Path jarOf(Resource root) {
        try {
            var url = root.getURL();
            return ResourceUtils.isJarURL(url)
                    ? ResourceUtils.getFile(ResourceUtils.extractJarFileURL(url)).toPath()
                    : null;
        } catch (IOException e) {
            log.debug("Not a jar file: {}", root, e);
            return null;
        }
    }
}
