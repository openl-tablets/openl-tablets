package org.openl.rules.ruleservice.deployer;

import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;

import lombok.extern.slf4j.Slf4j;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import org.openl.rules.dataformat.yaml.YamlMapperFactory;
import org.openl.rules.repository.RepositoryInstatiator;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.folder.FileChangesFromFolder;
import org.openl.util.FileSignatureHelper;
import org.openl.util.FileTool;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;
import org.openl.util.StringUtils;
import org.openl.util.ZipUtils;

/**
 * This class allows to deploy a zip-based project to a production repository.
 *
 * @author Vladyslav Pikus
 */
@Slf4j
public class RulesDeployerService implements Closeable {


    private static final String API_VERSION_SEPARATOR = "_V";
    private static final String PATH_SEPARATOR = "/";
    private static final String RULES_XML = "rules.xml";
    private static final String RULES_DEPLOY_XML = "rules-deploy.xml";
    private static final String DEFAULT_DEPLOYMENT_NAME = "openl_rules_";
    static final String DEFAULT_AUTHOR_NAME = "OpenL_Deployer";

    private final Repository deployRepo;
    private final String baseDeployPath;

    public RulesDeployerService(Repository repository, String baseDeployPath) {
        this.deployRepo = repository;
        if (deployRepo.supports().isLocal()) {
            // NOTE deployment path is not required for LocalRepository. It must be specified within URI
            this.baseDeployPath = "";
        } else {
            this.baseDeployPath = toFolder(baseDeployPath);
        }
    }

    public RulesDeployerService(UnaryOperator<String> properties) {
        this.deployRepo = RepositoryInstatiator.newRepository("production-repository", properties);
        if (deployRepo.supports().isLocal()) {
            // NOTE deployment path is not required for LocalRepository. It must be specified within URI
            this.baseDeployPath = "";
        } else {
            var deployPath = properties.apply("production-repository.base.path");
            this.baseDeployPath = toFolder(deployPath);
        }
    }

    /**
     * Returns the path with a trailing separator, so it names a folder. An empty path stays empty.
     */
    private static String toFolder(String path) {
        return path.isEmpty() || path.endsWith(PATH_SEPARATOR) ? path : path + PATH_SEPARATOR;
    }

    /**
     * Reads a value of an XML descriptor of the archive.
     *
     * <p>The descriptor comes from an uploaded archive: no external DTD, schema or entity it refers to is loaded.
     *
     * @return the trimmed value, or {@code null} when it is blank or the descriptor is not well-formed XML
     */
    private static String evaluateXPath(Path path, String expression) {
        try (var in = Files.newInputStream(path)) {
            // The parser of the JDK, whatever library on the class path offers another one: it knows the settings below
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var builder = factory.newDocumentBuilder();
            // Not well-formed content is told by the exception alone, neither printed nor logged
            builder.setErrorHandler(new DefaultHandler());
            var document = builder.parse(in);
            return StringUtils.trimToNull(XPathFactory.newDefaultInstance().newXPath().evaluate(expression, document));
        } catch (ParserConfigurationException | SAXException | XPathExpressionException | IOException ignored) {
            return null;
        }
    }

    /**
     * Deploys or redeploys target zip input stream
     *
     * @param name           original ZIP file name
     * @param in             zip input stream
     * @param ignoreIfExists if deployment was exist before and overridable is false, it will not be deployed, if true,
     *                       it will be overridden.
     */
    public void deploy(String name, InputStream in, boolean ignoreIfExists) throws IOException {
        Path archiveTmp = FileTool.createTempFile(StringUtils.isBlank(name) ? DEFAULT_DEPLOYMENT_NAME : name, ".zip");
        try {
            IOUtils.copyAndClose(in, Files.newOutputStream(archiveTmp));
            deployInternal(name, archiveTmp, ignoreIfExists);
        } finally {
            deleteQuietly(archiveTmp);
        }
    }

    public void deploy(InputStream in, boolean ignoreIfExists) throws IOException {
        deploy(null, in, ignoreIfExists);
    }

    /**
     * Deploys an archive of a file system.
     *
     * <p>An archive of another file system than the default one, such as an archive nested into a Spring Boot
     * executable jar, is deployed from its content under the name of its file.
     *
     * @param path           the archive
     * @param ignoreIfExists if deployment was exist before and overridable is false, it will not be deployed, if true,
     *                       it will be overridden.
     */
    public void deploy(Path path, boolean ignoreIfExists) throws IOException {
        if (path.getFileSystem() == FileSystems.getDefault()) {
            deployInternal(null, path, ignoreIfExists);
        } else {
            var name = FileUtils.getBaseName(path.getFileName().toString());
            // Read at once: a stream of Spring Boot reads no bytes into a buffer larger than the rest of the archive
            deploy(name, new ByteArrayInputStream(Files.readAllBytes(path)), ignoreIfExists);
        }
    }

    public boolean isReady() {
        try {
            deployRepo.validateConnection();
            return true;
        } catch (Exception e) {
            log.debug(e.getMessage(), e);
            return false;
        }
    }

    /**
     * Read a service by the given path name.
     *
     * @param deployPath deployPath of the service to read.
     * @throws IOException if not possible to read the file.
     */
    public void read(String deployPath, Set<String> projectsPath, OutputStream output) throws IOException {
        if (deployRepo.supports().folders()) {
            readFromFolders(deployPath, projectsPath, output);
        } else {
            readFromArchives(deployPath, projectsPath, output);
        }
    }

    private void readFromFolders(String deployPath, Set<String> projectsPath, OutputStream output) throws IOException {
        final var fullDeployPath = baseDeployPath + deployPath;
        try {
            if (Optional.ofNullable(deployRepo.check(fullDeployPath))
                    .map(FileData::getSize)
                    .filter(size -> size > FileData.UNDEFINED_SIZE)
                    .isPresent()) {
                var archive = deployRepo.read(fullDeployPath);
                if (archive != null) {
                    IOUtils.copyAndClose(archive.getStream(), output);
                    return;
                }
            }
        } catch (IOException ignored) {
            // OK
        }
        final var isDeployment = hasDeploymentDescriptor(fullDeployPath);
        final var isMultiProject = isDeployment || deployRepo.listFolders(fullDeployPath).size() > 1;

        final var basePath = (isMultiProject ? fullDeployPath
                : baseDeployPath + projectsPath.iterator().next()) + PATH_SEPARATOR;
        var files = deployRepo.list(basePath);
        try (var target = new ZipOutputStream(output)) {
            for (FileData fileData : files) {
                try (var fileItem = deployRepo.read(fileData.getName())) {
                    var targetEntry = new ZipEntry(fileItem.getData().getName().substring(basePath.length()));
                    target.putNextEntry(targetEntry);
                    var input = fileItem.getStream();
                    input.transferTo(target);
                }
            }
        }
    }

    private void readFromArchives(String deployPath, Set<String> projectsPath, OutputStream output) throws IOException {
        if (projectsPath.size() == 1) {
            IOUtils.copyAndClose(deployRepo.read(baseDeployPath + projectsPath.iterator().next()).getStream(),
                    output);
            return;
        }
        try (var target = new ZipOutputStream(output)) {
            target.putNextEntry(new ZipEntry(DeploymentDescriptor.YAML.getFileName()));
            target.write("name: ".getBytes(StandardCharsets.UTF_8));
            target.write(deployPath.getBytes(StandardCharsets.UTF_8));
            for (String projectPath : projectsPath) {
                final var projectFolder = projectPath.substring(deployPath.length() + 1) + "/";
                final var fullDeployPath = baseDeployPath + projectPath;
                try (var source = new ZipInputStream(deployRepo.read(fullDeployPath).getStream())) {
                    ZipEntry sourceEntry;
                    while ((sourceEntry = source.getNextEntry()) != null) {
                        var targetEntry = new ZipEntry(projectFolder + sourceEntry.getName());
                        target.putNextEntry(targetEntry);
                        if (!sourceEntry.isDirectory()) {
                            source.transferTo(target);
                        }
                    }
                }
            }
        }
    }

    private boolean hasDeploymentDescriptor(String deployPath) throws IOException {
        return deployRepo.check(deployPath + "/" + DeploymentDescriptor.YAML.getFileName()) != null || deployRepo
                .check(deployPath + "/" + DeploymentDescriptor.XML.getFileName()) != null;
    }

    /**
     * Delete a file or mark it as deleted.
     *
     * @param deployPath deployPath of the file to delete.
     * @return true if file has been deleted successfully or false if the file is absent or cannot be deleted.
     */
    public boolean delete(String deployPath, Set<String> projectsPath) throws IOException {
        if (deployRepo.supports().folders()) {
            var data = new FileData();
            data.setName(baseDeployPath + deployPath);
            data.setAuthor(new UserInfo(DEFAULT_AUTHOR_NAME));
            data.setComment("Delete deployment.");
            return deployRepo.deleteHistory(data);
        }
        var toDelete = projectsPath.stream().map(name -> baseDeployPath + name).map(name -> {
            var data = new FileData();
            data.setName(name);
            data.setAuthor(new UserInfo(DEFAULT_AUTHOR_NAME));
            data.setComment("Delete deployment.");
            return data;
        }).toList();
        return deployRepo.delete(toDelete);
    }

    private void deployInternal(String name, Path pathToArchive, boolean ignoreIfExists) throws IOException {
        validateSignature(pathToArchive);
        var originalName = name != null ? name : FileUtils.getBaseName(pathToArchive.getFileName().toString());
        try (FileSystem fs = FileSystems.newFileSystem(ZipUtils.toJarURI(pathToArchive), Map.of())) {
            final var root = fs.getPath("/");
            if (isRulesProject(root)) {
                var projectName = getProjectDescriptor(root)
                        .map(path -> evaluateXPath(path, "/project/name"))
                        .orElse(originalName);
                deployRegularProject(pathToArchive, projectName, ignoreIfExists, root);
            } else {
                var deploymentName = Stream
                        .of(DeploymentDescriptor.XML.getFileName(), DeploymentDescriptor.YAML.getFileName())
                        .map(root::resolve)
                        .filter(Files::exists)
                        .filter(Files::isRegularFile)
                        .map(RulesDeployerService::getDeploymentName)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(originalName);
                deployMultiProject(pathToArchive, ignoreIfExists, root, deploymentName);
            }
            log.info("Project '{}' has been uploaded.", pathToArchive.getFileName());
        }
    }

    // The finally block closes the streams of a whole list of items, which try-with-resources cannot declare.
    @SuppressWarnings("java:S2093")
    private void deployMultiProject(Path pathToArchive,
                                    boolean ignoreIfExists,
                                    Path root,
                                    String deploymentName) throws IOException {

        if (deployRepo.supports().folders()) {
            checkFolderName(deploymentName);
            if (!ignoreIfExists && isRulesDeployed(deploymentName)) {
                log.info("Module '{}' is skipped for deploy because it has been already deployed.", deploymentName);
                return;
            }
            BasicFileAttributes attrs = Files.readAttributes(pathToArchive, BasicFileAttributes.class);
            var dest = new FileData();
            dest.setName(baseDeployPath + deploymentName);
            dest.setAuthor(new UserInfo(DEFAULT_AUTHOR_NAME));
            dest.setSize(attrs.size());
            try (var changes = new FileChangesFromFolder(root, dest.getName())) {
                deployRepo.save(dest, changes, ChangesetType.FULL);
            }
        } else {
            // split zip to single-project deployment if repository doesn't support folders
            final var folders = listProjectFolders(root);
            var tmpArchives = new ArrayList<Path>();
            var fileItems = new ArrayList<FileItem>();
            try {
                for (Path folder : folders) {
                    var folderName = folder.getFileName().toString();
                    var fileData = createFileData(folder, deploymentName, folderName, ignoreIfExists);
                    if (fileData.isEmpty()) {
                        continue;
                    }
                    Path tmp = FileTool.createTempFile(folderName, ".zip");
                    tmpArchives.add(tmp);
                    try (var target = new ZipOutputStream(Files.newOutputStream(tmp))) {
                        zipFolder(folder, target);
                    }
                    BasicFileAttributes attrs = Files.readAttributes(tmp, BasicFileAttributes.class);
                    var dest = fileData.get();
                    dest.setSize(attrs.size());
                    fileItems.add(new FileItem(dest, Files.newInputStream(tmp)));
                }
                if (!fileItems.isEmpty()) {
                    deployRepo.save(fileItems);
                }
            } finally {
                fileItems.stream().map(FileItem::getStream).forEach(IOUtils::closeQuietly);
                tmpArchives.forEach(RulesDeployerService::deleteQuietly);
            }
        }
    }

    private static List<Path> listProjectFolders(Path root) throws IOException {
        try (var stream = Files.walk(root, 1)) {
            return stream.filter(path -> !root.equals(path)).filter(Files::isDirectory).map(folder -> {
                var s = folder.toString();
                if (s.endsWith("/")) {
                    return root.resolve(s.substring(0, s.length() - 1));
                }
                return folder;
            }).filter(RulesDeployerService::isRulesProject).toList();
        }
    }

    private static void zipFolder(Path folder, ZipOutputStream target) throws IOException {
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path p, BasicFileAttributes attr) throws IOException {
                if (!attr.isRegularFile()) {
                    return FileVisitResult.CONTINUE;
                }
                var targetEntry = new ZipEntry(folder.relativize(p).toString());
                target.putNextEntry(targetEntry);
                try (InputStream source = Files.newInputStream(p)) {
                    source.transferTo(target);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void deployRegularProject(Path pathToArchive,
                                      String projectName,
                                      boolean ignoreIfExists,
                                      Path root) throws IOException {
        var fileData = createFileData(root, projectName, projectName, ignoreIfExists);
        if (fileData.isPresent()) {
            var dest = fileData.get();
            if (deployRepo.supports().folders()) {
                try (var changes = new FileChangesFromFolder(root, dest.getName())) {
                    deployRepo.save(dest, changes, ChangesetType.FULL);
                }
            } else {
                BasicFileAttributes attrs = Files.readAttributes(pathToArchive, BasicFileAttributes.class);
                dest.setSize(attrs.size());
                try (InputStream inputStream = Files.newInputStream(pathToArchive)) {
                    deployRepo.save(dest, inputStream);
                }
            }
        }
    }

    private static String getDeploymentName(Path deploymentDescriptor) {
        if (DeploymentDescriptor.XML.getFileName().equals(deploymentDescriptor.getFileName().toString())) {
            return null;
        }
        try (InputStream fileStream = Files.newInputStream(deploymentDescriptor)) {
            return Optional.ofNullable(YamlMapperFactory.getYamlMapper().readValue(fileStream, Map.class))
                    .map(prop -> prop.get("name"))
                    .map(Object::toString)
                    .filter(StringUtils::isNotBlank)
                    .orElse(null);
        } catch (IOException e) {
            log.debug(e.getMessage(), e);
            return null;
        }
    }

    private Optional<FileData> createFileData(Path root,
                                              String deploymentName,
                                              String projectName,
                                              boolean ignoreIfExists) throws IOException {
        var apiVersion = Optional.of(RULES_DEPLOY_XML)
                .map(root::resolve)
                .filter(Files::isRegularFile)
                .map(path -> evaluateXPath(path, "/rules-deploy/version"))
                .filter(StringUtils::isNotBlank);

        if (apiVersion.isPresent()) {
            deploymentName += API_VERSION_SEPARATOR + apiVersion.get();
        }
        checkFolderName(deploymentName);
        checkFolderName(projectName);

        if (!ignoreIfExists && isRulesDeployed(deploymentName)) {
            log.info("Module '{}' is skipped for deploy because it has been already deployed.", deploymentName);
            return Optional.empty();
        }
        var dest = new FileData();
        var name = baseDeployPath + deploymentName;
        dest.setName(name + '/' + projectName);
        dest.setAuthor(new UserInfo(DEFAULT_AUTHOR_NAME));
        return Optional.of(dest);
    }

    /**
     * Refuses a name of a deployment or of a project that is not the name of a single folder, so the archive cannot
     * place its content elsewhere in the repository.
     *
     * @throws IllegalArgumentException when the name is empty, is {@code .} or {@code ..}, or has a path separator
     */
    private static void checkFolderName(String name) {
        if (name.isEmpty() || ".".equals(name) || "..".equals(name) || name.contains("/") || name.contains("\\")) {
            throw new IllegalArgumentException("Invalid deployment or project name '%s'.".formatted(name));
        }
    }

    private boolean isRulesDeployed(String deploymentName) throws IOException {
        var deployments = deployRepo.list(baseDeployPath + deploymentName + "/");
        return !deployments.isEmpty();
    }

    private static void validateSignature(Path path) {
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("Provided file is not an archive!");
        }
        var sign = FileSignatureHelper.readSignature(path);
        if (!FileSignatureHelper.isArchiveSign(sign)) {
            throw new IllegalArgumentException("Provided file is not an archive!");
        }
        if (FileSignatureHelper.isEmptyArchive(sign)) {
            throw new IllegalArgumentException("Cannot create a project from the given file. Zip file is empty.");
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.delete(path);
        } catch (IOException e) {
            log.debug(e.getMessage(), e);
        }
    }

    private static boolean isRulesProject(Path root) {
        if (getProjectDescriptor(root).isPresent()) {
            return true;
        }
        try (var stream = Files.walk(root, 1)) {
            return stream.anyMatch(file -> {
                try {
                    if (!Files.isHidden(file)) {
                        return Files.isRegularFile(file) && FileTypeHelper.isExcelFile(file.getFileName().toString());
                    }
                } catch (IOException e) {
                    log.debug(e.getMessage(), e);
                }
                return false;
            });
        } catch (IOException e) {
            log.debug(e.getMessage(), e);
            return false;
        }
    }

    private static Optional<Path> getProjectDescriptor(Path root) {
        return Optional.of(RULES_XML).map(root::resolve).filter(Files::isRegularFile);
    }

    @Override
    public void close() {
        // Close repo connection after validation
        IOUtils.closeQuietly(deployRepo);
    }
}
