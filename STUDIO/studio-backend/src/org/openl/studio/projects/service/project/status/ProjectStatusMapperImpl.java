package org.openl.studio.projects.service.project.status;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import org.openl.message.OpenLFileMessage;
import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.instantiation.IDependencyLoader;
import org.openl.rules.project.model.Module;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.ui.ProjectCompilationStatus;
import org.openl.rules.ui.ProjectModel;
import org.openl.studio.common.utils.DateTimes;
import org.openl.studio.projects.model.project.status.CompilationDetails;
import org.openl.studio.projects.model.project.status.CompilationMessages;
import org.openl.studio.projects.model.project.status.CompilationModules;
import org.openl.studio.projects.model.project.status.CompilationTests;
import org.openl.studio.projects.model.project.status.CompileState;
import org.openl.studio.projects.model.project.status.MessagePositions;
import org.openl.studio.projects.model.project.status.ModifiedBy;
import org.openl.studio.projects.model.project.status.ProjectStatusViewModel;
import org.openl.studio.projects.service.DetailedMessageDescriptionMapper;
import org.openl.studio.projects.service.project.changes.PendingChangesResolver;
import org.openl.studio.projects.service.project.compile.CompilationJob;
import org.openl.studio.projects.service.project.compile.CompilationJobRegistry;

@Service
@RequiredArgsConstructor
public class ProjectStatusMapperImpl implements ProjectStatusMapper {

    private final CompilationJobRegistry compilationJobRegistry;
    private final PendingChangesResolver pendingChangesResolver;
    private final DetailedMessageDescriptionMapper detailedMessageDescriptionMapper;

    /** How much of the status is asked for, and so how much work building it is worth. */
    @RequiredArgsConstructor
    private enum Detail {

        /** Everything the project screens show. */
        FULL(true, true, true, true, true),
        /** What a projects-list row shows: the counts, without the message list or the module names. */
        SUMMARY(false, false, false, true, true),
        /**
         * What a running compilation can tell about itself: how far it has come.
         *
         * <p>Resolving every message to its table reads the model under the same lock the compilation holds,
         * the changes not committed yet are read from disk, and counting the tests walks every method of what
         * is compiled so far — none of it is worth waiting for to say that three modules of twelve are built.
         * What is left out is carried by the full status that follows the compilation.
         *
         * <p>The messages about the localization files are listed even so: they are checked before the modules, and
         * name a line of a file rather than a table, so they are known and told without reading the model.
         */
        PROGRESS(false, true, true, false, false);

        private final boolean messageItems;
        private final boolean fileMessageItems;
        private final boolean moduleNames;
        private final boolean pendingChanges;
        private final boolean tests;
    }

    @Override
    public ProjectStatusViewModel map(RulesProject project) {
        return mapOpen(project, Detail.FULL);
    }

    @Override
    public ProjectStatusViewModel mapSummary(RulesProject project) {
        return mapOpen(project, Detail.SUMMARY);
    }

    @Override
    public ProjectStatusViewModel map(RulesProject project, @Nullable ProjectModel model) {
        return withProjectFields(project, map(project, model, Detail.FULL));
    }

    @Override
    public ProjectStatusViewModel mapProgress(RulesProject project, @Nullable ProjectModel model) {
        return withProjectFields(project, map(project, model, Detail.PROGRESS));
    }

    /** The status standing alone names its project, the branch and the revision it is on and its last modifier. */
    private ProjectStatusViewModel withProjectFields(RulesProject project, ProjectStatusViewModel status) {
        var builder = status.toBuilder()
                .projectId(project.getProjectId());
        if (project.isSupportsBranches()) {
            builder.branch(project.getBranch());
        }
        Optional.ofNullable(project.getFileData()).ifPresent(fileData -> {
            Optional.ofNullable(fileData.getVersion()).ifPresent(builder::revision);
            builder.lastModifiedBy(mapLastModifiedBy(fileData));
        });
        return builder.build();
    }

    /**
     * The status of the project as the session holds it now, idle when the session does not have it open.
     *
     * <p>A status does not wait for the requests at work with another project. The session may open another project
     * while the status is read, and the status is then read again.
     */
    private ProjectStatusViewModel mapOpen(RulesProject project, Detail detail) {
        CompilationJob job;
        ProjectStatusViewModel status;
        do {
            job = findJob(project);
            status = map(project, modelOf(job), detail);
        } while (job != null && findJob(project) != job);
        return status;
    }

    // Read-only check: do not initiate any compilation. A status read must only
    // report whatever is already registered in the client-scoped compilation registry.
    private @Nullable CompilationJob findJob(RulesProject project) {
        return compilationJobRegistry.find(project.getProjectId(), project.getBranch()).orElse(null);
    }

    private static @Nullable ProjectModel modelOf(@Nullable CompilationJob job) {
        return job == null ? null : job.project();
    }

    private ProjectStatusViewModel map(RulesProject project, @Nullable ProjectModel model, Detail detail) {
        var builder = ProjectStatusViewModel.builder();
        if (model == null) {
            builder.compileState(CompileState.IDLE);
        } else {
            var compilationStatus = model.getCompilationStatus();
            builder.compileState(deriveCompileState(model, compilationStatus));
            builder.compilation(mapCompilationDetails(model, compilationStatus, detail));
            if (model.isManualCompileNeeded()) {
                builder.manualCompileNeeded(Boolean.TRUE);
            }
            if (model.isChangedOnDisk()) {
                builder.changedOnDisk(Boolean.TRUE);
            }
        }
        if (detail.pendingChanges) {
            builder.pendingChanges(pendingChangesResolver.resolve(project));
        }
        return builder.build();
    }

    @Override
    public ProjectStatusViewModel withFileChecks(ProjectStatusViewModel status,
                                                 Collection<OpenLMessage> messages,
                                                 Path projectFolder,
                                                 boolean items) {
        if (status.compilation() != null || messages.isEmpty()) {
            return status;
        }
        var counts = CompilationMessages.builder()
                .total(messages.size())
                .errors(countOf(messages, Severity.ERROR))
                .warnings(countOf(messages, Severity.WARN));
        if (items) {
            counts.items(detailedMessageDescriptionMapper.mapFileMessages(messages, projectFolder,
                    MessagePositions.FILE));
        }
        return status.toBuilder()
                .compilation(CompilationDetails.builder().messages(counts.build()).build())
                .build();
    }

    private static int countOf(Collection<OpenLMessage> messages, Severity severity) {
        return (int) messages.stream().filter(message -> message.getSeverity() == severity).count();
    }

    private ModifiedBy mapLastModifiedBy(FileData fileData) {
        var authorBuilder = ModifiedBy.builder();
        Optional.ofNullable(fileData.getAuthor())
                .map(UserInfo::getName)
                .ifPresent(authorBuilder::author);
        Optional.ofNullable(fileData.getModifiedAt())
                .map(DateTimes::atSystemZone)
                .ifPresent(authorBuilder::date);
        return authorBuilder.build();
    }

    private CompileState deriveCompileState(ProjectModel projectModel, ProjectCompilationStatus compilationStatus) {
        if (projectModel.isCompilationCancelled()) {
            // A compilation told to stop leaves the project part-compiled: neither running any more, nor finished.
            return CompileState.CANCELLED;
        }
        if (projectModel.isCompilationInProgress() || !isCompilationCompleted(projectModel)) {
            return CompileState.COMPILING;
        }
        if (compilationStatus.getErrorsCount() > 0) {
            return CompileState.ERRORS;
        }
        if (compilationStatus.getWarningsCount() > 0) {
            return CompileState.WARNINGS;
        }
        return CompileState.OK;
    }

    /**
     * Compilation is considered finished when the project-wide flag is set OR when the
     * current module is configured as "compile this module only" — single-module compiles
     * finish synchronously in {@code setModuleInfo} and never flip the project-wide flag.
     */
    private static boolean isCompilationCompleted(ProjectModel projectModel) {
        if (projectModel.isProjectCompilationCompleted()) {
            return true;
        }
        return compilesThisModuleOnly(projectModel.getModuleInfo());
    }

    /** Whether the module is compiled on its own, without the rest of its project. */
    private static boolean compilesThisModuleOnly(@Nullable Module module) {
        var configuration = module == null ? null : module.getWebstudioConfiguration();
        return configuration != null && configuration.isCompileThisModuleOnly();
    }

    private CompilationDetails mapCompilationDetails(ProjectModel projectModel,
                                                     ProjectCompilationStatus compilationStatus,
                                                     Detail detail) {
        return CompilationDetails.builder()
                .messages(mapMessages(projectModel, compilationStatus, detail))
                .modules(mapModules(projectModel, compilationStatus, detail.moduleNames))
                .tests(detail.tests ? mapTests(projectModel) : null)
                .build();
    }

    private CompilationTests mapTests(ProjectModel projectModel) {
        var testMethods = projectModel.getAllTestMethods();
        return CompilationTests.builder()
                .total(testMethods == null ? 0 : testMethods.length)
                .build();
    }

    private CompilationMessages mapMessages(ProjectModel projectModel,
                                            ProjectCompilationStatus compilationStatus,
                                            Detail detail) {
        var allMessages = compilationStatus.getAllMessage();
        var builder = CompilationMessages.builder()
                .total(allMessages.size())
                .errors(compilationStatus.getErrorsCount())
                .warnings(compilationStatus.getWarningsCount());
        // The projects list shows only the counts; resolving each message to its table and module is
        // the expensive part, so the list build (mapSummary) skips it and leaves items unset.
        if (detail.messageItems) {
            builder.items(detailedMessageDescriptionMapper.mapSorted(allMessages, projectModel));
        } else if (detail.fileMessageItems) {
            var fileMessages = allMessages.stream()
                    .filter(OpenLFileMessage.class::isInstance)
                    .toList();
            if (!fileMessages.isEmpty()) {
                builder.items(detailedMessageDescriptionMapper.mapSorted(fileMessages, projectModel));
            }
        }
        return builder.build();
    }

    private CompilationModules mapModules(ProjectModel projectModel, ProjectCompilationStatus compilationStatus,
                                          boolean includeNames) {
        var total = compilationStatus.getModulesCount();
        if (total == 0) {
            return CompilationModules.empty();
        }
        var builder = CompilationModules.builder()
                .total(total)
                .compiled(compilationStatus.getModulesCompiled());
        // The projects list shows only the counts; the compiled-module names require walking the loader
        // graph, so the list build (mapSummary) skips them.
        if (includeNames) {
            builder.compiledModules(resolveCompiledModuleNames(projectModel));
        }
        return builder.build();
    }

    private static List<String> resolveCompiledModuleNames(ProjectModel projectModel) {
        var moduleInfo = projectModel.getModuleInfo();
        // Single-module compile path: the opened module is the whole cycle, so it is named once it is built.
        if (moduleInfo != null && compilesThisModuleOnly(moduleInfo)) {
            return projectModel.isOpenedModuleCompiled() ? List.of(moduleInfo.getName()) : List.of();
        }
        return collectCompiledModuleNames(projectModel, moduleInfo);
    }

    private static List<String> collectCompiledModuleNames(ProjectModel projectModel, @Nullable Module currentModule) {
        var dependencyManager = projectModel.getWebStudioWorkspaceDependencyManager();
        if (dependencyManager == null || currentModule == null) {
            return List.of();
        }
        var loaders = dependencyManager.findLoadersCompiledWith(currentModule.getProject());
        if (loaders.isEmpty()) {
            return List.of();
        }
        var projectCompilationCompleted = projectModel.isProjectCompilationCompleted();
        var openedModuleCompiled = projectModel.isOpenedModuleCompiled();
        return loaders.stream()
                .filter(loader -> !loader.isProjectLoader()
                        && isCompiled(loader, currentModule, projectCompilationCompleted, openedModuleCompiled))
                .map(loader -> loader.getModule().getName())
                .toList();
    }

    private static boolean isCompiled(IDependencyLoader loader,
                                      Module currentModule,
                                      boolean projectCompilationCompleted,
                                      boolean openedModuleCompiled) {
        // Once the project-wide flag flips, every module loader has its compiled dependency
        // attached, so the ref-based check below is also true here — kept as an explicit
        // shortcut.
        if (projectCompilationCompleted) {
            return true;
        }
        var loaderModule = loader.getModule();
        // The opened module's compilation finishes inside setModuleInfo and its result is stored on the model
        // as openedModuleCompiledOpenClass rather than on the loader, so the model is asked about it. Until it
        // answers, that module is being compiled — which is the very thing a reader is waiting to stop.
        if (Objects.equals(loaderModule.getName(), currentModule.getName())
                && Objects.equals(loader.getProject(), currentModule.getProject())) {
            return openedModuleCompiled;
        }
        return loader.getRefToCompiledDependency() != null;
    }

}
