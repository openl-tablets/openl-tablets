package org.openl.rules.webstudio.web.repository;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.zip.ZipInputStream;

import org.jspecify.annotations.Nullable;

import org.openl.rules.common.ProjectDescriptor;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.folder.FileChangesFromZip;
import org.openl.rules.webstudio.web.repository.deployment.DeploymentManifestBuilder;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.rules.workspace.dtr.impl.FileMappingData;
import org.openl.util.FileTool;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;

class FileChangesToDeploy implements Iterable<FileItem>, Closeable {
    private final DesignTimeRepository designRepo;
    private final List<ProjectDescriptor> descriptors;
    private final String rulesPath;
    private final String deploymentPath;
    private final String username;
    /** The protected files of a project, which a deployment leaves out. */
    private final ProjectFiles projectFiles;
    private final DeploymentExtras extras;

    private InputStream openedStream;
    /** The archive of the project being deployed, repacked with its manifest; deleted once it is deployed. */
    private @Nullable Path repacked;

    /**
     * @param extras what the deployment carries from the Maven repository, written after the files of the projects
     */
    FileChangesToDeploy(Collection<ProjectDescriptor> projectDescriptors,
                        DesignTimeRepository designRepo,
                        String rulesPath,
                        String deploymentPath,
                        String username,
                        ProjectFiles projectFiles,
                        DeploymentExtras extras) {
        this.descriptors = new ArrayList<>(projectDescriptors);
        this.designRepo = designRepo;
        this.rulesPath = rulesPath;
        this.deploymentPath = deploymentPath;
        this.username = username;
        this.projectFiles = projectFiles;
        this.extras = extras;
    }

    @Override
    public Iterator<FileItem> iterator() {
        return new DeploymentFilesIterator();
    }

    /**
     * Iterates over the files of every project to deploy, one project after another, and then over what the
     * deployment carries from the Maven repository that the projects do not hold themselves.
     */
    private final class DeploymentFilesIterator implements Iterator<FileItem> {
        private int descriptorIndex;
        private Iterator<FileItem> projectIterator;
        private boolean extrasStarted;
        private final Set<String> written = new HashSet<>();

        @Override
        public boolean hasNext() {
            if (projectIterator != null && projectIterator.hasNext()) {
                return true;
            }

            if (descriptorIndex < descriptors.size()) {
                var pd = descriptors.get(descriptorIndex++);
                var repositoryId = pd.repositoryId();
                if (repositoryId == null) {
                    repositoryId = designRepo.getRepositories().getFirst().getId();
                }
                var repository = designRepo.getRepository(repositoryId);
                var version = pd.projectVersion().getVersionName();
                var projectName = pd.projectName();
                var projectPath = pd.path();
                var branch = pd.branch();
                AProject designProject;
                try {
                    designProject = designRepo.getProjectByPath(repositoryId, branch, projectPath, version);
                } catch (IOException e) {
                    throw new UnreadableProjectException(projectName, e);
                }
                var projectVersion = resolveProjectVersion(repository, designProject, projectName, version);
                var manifestBuilder = new DeploymentManifestBuilder()
                        .setBuiltBy(username)
                        .setBuildNumber(pd.projectVersion().getRevision())
                        .setImplementationTitle(projectName)
                        .setImplementationVersion(projectVersion);
                if (branch != null) {
                    manifestBuilder.setBuildBranch(branch);
                }
                var technicalName = designProject == null ? projectName : designProject.getName();
                projectIterator = getProjectIterator(repository, technicalName, version, manifestBuilder);
                return projectIterator.hasNext();
            } else if (!extrasStarted) {
                extrasStarted = true;
                projectIterator = extrasIterator();
                return projectIterator.hasNext();
            }
            return false;
        }

        /** The libraries of the projects and the files of the downloaded projects, but what was written already. */
        private Iterator<FileItem> extrasIterator() {
            var files = new LinkedHashMap<String, Path>();
            for (var pd : descriptors) {
                var folder = deploymentPath + pd.projectName() + "/";
                extras.libraryEntries(pd.projectName()).forEach((entry, file) -> files.put(folder + entry, file));
            }
            extras.projects().forEach((name, project) -> DeploymentExtras.projectEntries(project)
                    .forEach((entry, file) -> files.put(deploymentPath + name + "/" + entry, file)));
            files.keySet().removeAll(written);
            return files.entrySet().stream().map(file -> new FileItem(file.getKey(), open(file.getValue()))).iterator();
        }

        private InputStream open(Path file) {
            try {
                IOUtils.closeQuietly(openedStream);
                openedStream = Files.newInputStream(file);
                return openedStream;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /**
         * The version the manifest of the project tells: who changed it last, and when.
         *
         * @param designProject the project found at its path, or {@code null} when none is there
         * @return the version, or {@code null} when it cannot be read
         */
        private @Nullable String resolveProjectVersion(Repository repository,
                                                       @Nullable AProject designProject,
                                                       String projectName,
                                                       String version) {
            try {
                FileData historyData;
                if (repository.supports().folders()) {
                    historyData = designProject == null ? null : designProject.getFileData();
                } else {
                    historyData = repository.checkHistory(rulesPath + projectName, version);
                }
                return RepositoryUtils.buildProjectVersion(historyData);
            } catch (IOException ignored) {
                return null;
            }
        }

        private Iterator<FileItem> getProjectIterator(Repository baseRepo,
                                                      String projectName,
                                                      String version,
                                                      DeploymentManifestBuilder manifestBuilder) {
            try {
                if (baseRepo.supports().folders()) {
                    // Project in design repository is stored as a folder
                    var srcProjectPath = rulesPath + projectName;
                    Repository repository = RepositoryUtils
                            .getRepositoryForVersion(designRepo, baseRepo, rulesPath, projectName, version);
                    if (repository.supports().mappedFolders()) {
                        srcProjectPath = ((FolderMapper) repository).getRealPath(srcProjectPath);
                    }
                    srcProjectPath += "/";
                    var listed = repository.listFiles(srcProjectPath, version);
                    if (listed.isEmpty()) {
                        throw new FileNotFoundException("No file is found in '%s'.".formatted(srcProjectPath));
                    }
                    var files = new ArrayList<FileData>();
                    for (var file : listed) {
                        // A repository mapping its folders names the files by their external paths, while the
                        // project path is the internal one: the path in the project is cut from the internal path.
                        var inProject = FileMappingData.internalPathOf(file).substring(srcProjectPath.length());
                        if (RepositoryUtils.isDeployed(inProject, projectFiles)) {
                            files.add(file);
                        }
                    }
                    return new FolderIterator(repository, files, projectName, manifestBuilder.build());
                }
                // Project in design repository is stored as a zip file
                var srcPrj = baseRepo.readHistory(rulesPath + projectName, version);
                if (srcPrj == null) {
                    throw new FileNotFoundException("File '%s' for version %s is not found."
                            .formatted(rulesPath + projectName, version));
                }
                IOUtils.closeQuietly(openedStream);
                var stream = new ZipInputStream(addManifestIntoArchive(srcPrj.getStream(), manifestBuilder.build()));
                openedStream = stream;
                return new FileChangesFromZip(stream, deploymentPath + projectName).iterator();
            } catch (Exception e) {
                throw new UnreadableProjectException(projectName, e);
            }
        }

        @Override
        public FileItem next() {
            var item = projectIterator.next();
            written.add(item.getData().getName());
            return item;
        }

        @Override
        public void remove() {
            throw new UnsupportedOperationException("Remove is not supported");
        }

        /**
         * The archive repacked with the manifest. It goes through a temporary file, as a project may be too large to
         * be held in memory: the file of the previous project is deleted, and the last one on {@link #close()}.
         */
        private InputStream addManifestIntoArchive(InputStream in, Manifest manifest) throws IOException {
            deleteRepacked();
            var file = FileTool.createTempFile("openl-deployment", ".zip");
            repacked = file;
            try (in; var out = new BufferedOutputStream(Files.newOutputStream(file))) {
                RepositoryUtils.includeManifestAndRepackArchive(in, out, manifest);
            }
            return new BufferedInputStream(Files.newInputStream(file));
        }
    }

    @Override
    public void close() {
        IOUtils.closeQuietly(openedStream);
        openedStream = null;
        deleteRepacked();
    }

    private void deleteRepacked() {
        if (repacked != null) {
            FileUtils.deleteQuietly(repacked);
            repacked = null;
        }
    }

    private final class FolderIterator implements Iterator<FileItem> {
        private final Repository baseRepo;
        private final List<FileData> files;
        private final String projectName;
        private int fileIndex;
        private final FileItem manifest;
        private boolean writeManifest;

        private FolderIterator(Repository baseRepo,
                               List<FileData> files,
                               String projectName,
                               Manifest manifest) throws IOException {
            this.baseRepo = baseRepo;
            this.files = files;
            this.projectName = projectName;
            if (manifest != null) {
                var out = new ByteArrayOutputStream();
                manifest.write(out);
                this.manifest = new FileItem(deploymentPath + getBusinessName(projectName) + "/" + JarFile.MANIFEST_NAME,
                        new ByteArrayInputStream(out.toByteArray()));
                this.writeManifest = true;
            } else {
                this.manifest = null;
                this.writeManifest = false;
            }
        }

        @Override
        public boolean hasNext() {
            return writeManifest || fileIndex < files.size();
        }

        @Override
        public FileItem next() {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            if (writeManifest) {
                writeManifest = false;
                return manifest;
            }
            var file = files.get(fileIndex++);
            var srcFileName = getBusinessName(file.getName());
            var fileTo = deploymentPath + srcFileName.substring(rulesPath.length());
            FileItem fileItem;
            try {
                fileItem = baseRepo.readHistory(FileMappingData.internalPathOf(file), file.getVersion());
                IOUtils.closeQuietly(openedStream);
                openedStream = fileItem.getStream();
                return new FileItem(fileTo, openedStream);
            } catch (Exception e) {
                throw new UnreadableProjectException(projectName, e);
            }
        }

        @Override
        public void remove() {
            throw new UnsupportedOperationException("Remove is not supported");
        }

        private String getBusinessName(String mappedPath) {
            if (baseRepo.supports().mappedFolders()) {
                return ((FolderMapper) baseRepo).getBusinessName(mappedPath);
            }

            return mappedPath;
        }
    }
}
