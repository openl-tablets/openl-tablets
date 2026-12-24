package org.openl.rules.webstudio.web.repository;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.jar.Manifest;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.PropertyResolver;

import org.openl.rules.common.ProjectDescriptor;
import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.webstudio.web.admin.RepositoryConfiguration;
import org.openl.rules.webstudio.web.repository.deployment.DeploymentManifestBuilder;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.util.FileTool;
import org.openl.util.FileUtils;
import org.openl.util.StringUtils;

/**
 * Deployment manager
 *
 * @author Andrey Naumenko
 */
@Slf4j
public class DeploymentManager implements InitializingBean {
    private static final String API_VERSION_SEPARATOR = "_V";
    private static final String PATH_SEPARATOR = "/";

    @Setter
    private String[] initialProductionRepositoryConfigNames;
    @Setter
    private DesignTimeRepository designRepository;
    @Setter
    private PropertyResolver propertyResolver;
    /** The protected files of a project, which a deployment leaves out. */
    @Setter
    private ProjectFiles projectFiles;

    private final Set<String> deployers = new HashSet<>();
    @Setter
    private RepositoryFactoryProxy repositoryFactoryProxy;

    public void addRepository(String repositoryConfigName) {
        deployers.add(repositoryConfigName);
    }

    public Collection<String> getRepositoryConfigNames() {
        return deployers;
    }

    /**
     * Deploys the projects of the request.
     *
     * @return the name of the deployment
     */
    public String deploy(DeploymentRequest request) throws DeploymentException {
        if (!deployers.contains(request.productionRepositoryId())) {
            throw new IllegalArgumentException("Repository '%s' is not found.".formatted(request.productionRepositoryId()));
        }
        try {
            var sb = new StringBuilder(request.name());
            var apiVersion = request.downloadedFolder() == null
                    ? getApiVersion(request.name(), request.projectDescriptors())
                    : readApiVersion(request.downloadedFolder());
            if (apiVersion != null) {
                sb.append(API_VERSION_SEPARATOR).append(apiVersion);
            }
            var id = sb.toString();

            var deployRepo = repositoryFactoryProxy.getRepositoryInstance(request.productionRepositoryId());
            var deploymentsPath = repositoryFactoryProxy.getBasePath(request.productionRepositoryId());

            var deploymentName = deploymentsPath + id;
            var deploymentPath = deploymentName + PATH_SEPARATOR;

            var rulesPath = designRepository.getRulesLocation();
            if (deployRepo.supports().folders()) {
                try (var changes = new FileChangesToDeploy(request.projectDescriptors(),
                        designRepository,
                        rulesPath,
                        deploymentPath,
                        request.currentUser().getUserName(),
                        projectFiles,
                        request.extras())) {
                    deployRepo.save(fileData(request, deploymentName), changes, ChangesetType.FULL);
                }
            } else {
                var existingProjects = deployRepo.list(deploymentPath);
                var projectsToDelete = findProjectsToDelete(existingProjects, request);
                for (FileData fileData : projectsToDelete) {
                    fileData.setAuthor(request.currentUser().getUserInfo());
                    deployRepo.delete(fileData);
                }

                for (ProjectDescriptor pd : request.projectDescriptors()) {
                    deployProject(request, pd, deployRepo, rulesPath, deploymentPath);
                }
                for (var project : request.extras().projects().entrySet()) {
                    deployDownloadedProject(request, project.getKey(), project.getValue(), deployRepo, deploymentPath);
                }
            }
            return id;
        } catch (Exception e) {
            throw new DeploymentException("Failed to deploy: " + e.getMessage(), e);
        }
    }

    /**
     * Saves the project version to a deployment repository that stores each project as an archive of its own.
     */
    private void deployProject(DeploymentRequest request,
                               ProjectDescriptor pd,
                               Repository deployRepo,
                               String rulesPath,
                               String deploymentPath) throws IOException, ProjectException {
        var repositoryId = pd.repositoryId();
        if (repositoryId == null) {
            repositoryId = designRepository.getRepositories().getFirst().getId();
        }
        var designRepo = designRepository.getRepository(repositoryId);
        var version = pd.projectVersion().getVersionName();
        var projectName = pd.projectName();
        var projectPath = pd.path();
        var branch = pd.branch();

        var dest = fileData(request, deploymentPath + projectName);

        var manifestBuilder = new DeploymentManifestBuilder()
                .setBuiltBy(request.currentUser().getUserName())
                .setBuildNumber(pd.projectVersion().getRevision())
                .setImplementationTitle(projectName);
        if (pd.branch() != null) {
            manifestBuilder.setBuildBranch(pd.branch());
        }

        if (designRepo.supports().folders()) {
            AProject designProject;
            try {
                designProject = designRepository.getProjectByPath(repositoryId, branch, projectPath, version);
            } catch (IOException e) {
                // Refused as a deployment to a repository of folders refuses it, not as a failure of the server.
                throw new UnreadableProjectException(projectName, e);
            }
            if (designProject == null) {
                throw new UnreadableProjectException(projectName,
                        new FileNotFoundException("No project is found in '%s'.".formatted(projectPath)));
            }
            manifestBuilder.setImplementationVersion(RepositoryUtils.buildProjectVersion(designProject.getFileData()));
            var designProjectName = designProject.getName();
            var versionRepo = RepositoryUtils.getRepositoryForVersion(designRepository,
                    designRepo,
                    rulesPath,
                    designProjectName,
                    version);
            var manifest = manifestBuilder.build();
            save(deployRepo, dest, out -> RepositoryUtils.archive(versionRepo, rulesPath, designProjectName, version,
                    out, manifest, projectFiles), request.extras().libraryEntries(projectName));
        } else {
            var historyData = designRepo.checkHistory(rulesPath + projectName, version);
            manifestBuilder.setImplementationVersion(RepositoryUtils.buildProjectVersion(historyData));
            var srcPrj = designRepo.readHistory(rulesPath + projectName, version);
            if (srcPrj == null) {
                throw new UnreadableProjectException(projectName,
                        new FileNotFoundException("File '%s' for version %s is not found."
                                .formatted(rulesPath + projectName, version)));
            }
            includeManifestIntoArchiveAndSave(deployRepo,
                    dest,
                    srcPrj.getStream(),
                    manifestBuilder.build(),
                    request.extras().libraryEntries(projectName));
        }
    }

    /** Saves a project downloaded from the Maven repository, as it was unpacked, as an archive of its own. */
    private void deployDownloadedProject(DeploymentRequest request,
                                         String name,
                                         Path folder,
                                         Repository deployRepo,
                                         String deploymentPath) throws IOException {
        save(deployRepo, fileData(request, deploymentPath + name), out -> DeploymentExtras.archive(folder, out),
                Map.of());
    }

    /** What is recorded about a file of the deployment: its name, and the author and the comment of the request. */
    private static FileData fileData(DeploymentRequest request, String name) {
        var data = new FileData();
        data.setName(name);
        data.setAuthor(request.currentUser().getUserInfo());
        data.setComment(request.comment());
        return data;
    }

    public String validateOnMainBranch(DeploymentRequest request) {
        var projectDescriptors = request.projectDescriptors();
        if (projectDescriptors == null || projectDescriptors.isEmpty() || request.productionRepositoryId() == null) {
            return null;
        }
        if (!new RepositoryConfiguration(request.productionRepositoryId(), propertyResolver).getSettings().isMainBranchOnly()) {
            return null;
        }

        return projectDescriptors.stream()
                .filter(Objects::nonNull)
                .map(x -> {
                    var repo = designRepository.getRepository(x.repositoryId());
                    if (repo == null) {
                        return null;
                    }
                    if (!repo.supports().branches()) {
                        return null;
                    }
                    var repoMainBranch = ((BranchRepository) repo).getBranch();
                    if (repoMainBranch.equals(x.branch())) {
                        return null;
                    }
                    return repoMainBranch;
                })
                .filter(Objects::nonNull)
                .findFirst().orElse(null);
    }

    private void includeManifestIntoArchiveAndSave(Repository deployRepo,
                                                   FileData dest,
                                                   InputStream in,
                                                   Manifest manifest,
                                                   Map<String, Path> libraries) throws ProjectException {
        try (in) {
            save(deployRepo, dest, out -> RepositoryUtils.includeManifestAndRepackArchive(in, out, manifest),
                    libraries);
        } catch (IOException e) {
            throw new ProjectException(e.getMessage(), e);
        }
    }

    /**
     * Saves the archive of a project with the libraries added that it does not hold itself.
     *
     * <p>The archive goes through temporary files, which are deleted once it is saved: a project and its libraries
     * may be too large to be held in memory.
     *
     * @param archive   writes the archive of the project
     * @param libraries the libraries to add, by their path inside the archive
     */
    private static void save(Repository deployRepo,
                             FileData dest,
                             ArchiveWriter archive,
                             Map<String, Path> libraries) throws IOException {
        var written = FileTool.createTempFile("openl-deployment", ".zip");
        Path withLibraries = null;
        try {
            try (var out = new BufferedOutputStream(Files.newOutputStream(written))) {
                archive.writeTo(out);
            }
            var saved = written;
            if (!libraries.isEmpty()) {
                withLibraries = FileTool.createTempFile("openl-deployment", ".zip");
                try (var in = new BufferedInputStream(Files.newInputStream(written));
                     var out = new BufferedOutputStream(Files.newOutputStream(withLibraries))) {
                    DeploymentExtras.copyWithEntries(in, libraries, out);
                }
                saved = withLibraries;
            }
            dest.setSize(Files.size(saved));
            try (var in = new BufferedInputStream(Files.newInputStream(saved))) {
                deployRepo.save(dest, in);
            }
        } finally {
            FileUtils.deleteQuietly(written);
            if (withLibraries != null) {
                FileUtils.deleteQuietly(withLibraries);
            }
        }
    }

    /** Writes an archive to a stream, which it closes once the archive is written. */
    @FunctionalInterface
    private interface ArchiveWriter {
        void writeTo(OutputStream out) throws IOException;
    }

    /**
     * The projects of the deployment that are deployed no more. A project deployed again, of a design repository or
     * downloaded from the Maven repository, replaces its previous version instead.
     */
    private static List<FileData> findProjectsToDelete(List<FileData> existingProjects, DeploymentRequest request) {
        var deployed = new HashSet<>(request.extras().projects().keySet());
        request.projectDescriptors().forEach(pd -> deployed.add(pd.projectName()));
        return existingProjects.stream()
                .filter(file -> !deployed.contains(file.getName().substring(file.getName().lastIndexOf('/') + 1)))
                .toList();
    }

    private String getApiVersion(String deploymentName, Collection<ProjectDescriptor> projectDescriptors) {
        for (var pd : projectDescriptors) {
            try {
                var apiVersion = readApiVersion(pd);
                if (apiVersion != null) {
                    return apiVersion;
                }
            } catch (Exception e) {
                log.error(
                        """
                        Project loading from repository was failed! \
                        Project with name '{}' in deploy configuration '{}' has been skipped.""",
                        pd.projectName(),
                        deploymentName,
                        e);
            }
        }

        return null;
    }

    /** The API version the {@code rules-deploy.xml} of the project in the folder tells, if any. */
    private static @Nullable String readApiVersion(Path projectFolder) {
        var rulesDeploy = RulesDeploy.read(projectFolder);
        var apiVersion = rulesDeploy == null ? null : rulesDeploy.getVersion();
        return StringUtils.isNotBlank(apiVersion) ? apiVersion : null;
    }

    private @Nullable String readApiVersion(ProjectDescriptor pd) throws IOException {
        try {
            var repositoryId = pd.repositoryId();
            if (repositoryId == null) {
                repositoryId = designRepository.getRepositories().getFirst().getId();
            }
            var branch = pd.branch();
            var projectPath = pd.path();
            AProject project;
            if (projectPath != null) {
                project = designRepository.getProjectByPath(repositoryId,
                        branch,
                        projectPath,
                        pd.projectVersion().getVersionName());
            } else {
                project = designRepository
                        .getProject(repositoryId, pd.projectName(), pd.projectVersion());
            }

            var artifact = project.getArtefact(RulesDeploy.FILE_NAME);
            if (artifact instanceof AProjectResource resource) {
                try (var content = resource.getContent()) {
                    // A file that cannot be parsed tells no version
                    var rulesDeploy = RulesDeploy.read(content);
                    var apiVersion = rulesDeploy == null ? null : rulesDeploy.getVersion();
                    if (StringUtils.isNotBlank(apiVersion)) {
                        return apiVersion;
                    }
                }
            }
        } catch (ProjectException ignored) {
            // a project without a rules deploy file gives no API version
        }
        return null;
    }

    public Repository getDeployRepository(String repositoryConfigName) {
        return repositoryFactoryProxy.getRepositoryInstance(repositoryConfigName);
    }

    /** The folder of the deployment repository that holds its deployments. */
    public String getBasePath(String repositoryConfigName) {
        return repositoryFactoryProxy.getBasePath(repositoryConfigName);
    }

    @Override
    public void afterPropertiesSet() {
        if (initialProductionRepositoryConfigNames != null) {
            for (String repositoryConfigName : initialProductionRepositoryConfigNames) {
                addRepository(repositoryConfigName);
            }
        }
    }
}
