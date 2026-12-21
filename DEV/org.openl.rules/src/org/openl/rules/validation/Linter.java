package org.openl.rules.validation;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.message.OpenLMessage;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableIds;

/**
 * The linter. It tells what the tables of a whole compiled project do not need.
 *
 * <p>The engine runs it at the end of a compilation outside the execution mode, once every module of the project is
 * compiled. A module that another module depends on is not checked alone: it does not see the modules that use it.
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Linter {

    private static final List<LintCheck> CHECKS = List.of(DatatypeUsageCheck.getInstance(),
            ImportUsageCheck.getInstance());

    /**
     * The messages about a project. Only the modules of the project are checked, not the modules of another project
     * that they depend on.
     *
     * <p>The linter does not change the compilation. Thus a failure of one check leaves the compilation and the other
     * checks as they are. The failure is logged, and that check tells nothing.
     *
     * @param project the compiled project, or the only module of a project
     * @return the messages, which are {@link org.openl.message.OpenLLintMessage}
     */
    public static List<OpenLMessage> check(CompiledOpenClass project) {
        var module = ValidationUtils.moduleOf(project);
        if (module == null) {
            return List.of();
        }
        var folders = foldersOf(module);
        return LintScope.of(project, checked -> isIn(checked, folders))
                .stream()
                .flatMap(scope -> CHECKS.stream().flatMap(check -> messagesOf(check, scope)))
                .toList();
    }

    private static Stream<OpenLMessage> messagesOf(LintCheck check, LintScope scope) {
        try {
            return check.check(scope).stream();
        } catch (RuntimeException | LinkageError e) {
            log.warn("Failed to run the linter check {}.", check.getClass().getSimpleName(), e);
            return Stream.empty();
        }
    }

    /**
     * The folders of the compiled project. A module of a project tells its own folder. A project of several modules
     * compiles as a module of no file that depends on each of its modules, so these tell the folder.
     */
    private static Set<Path> foldersOf(XlsModuleOpenClass module) {
        var folder = folderOf(module);
        if (folder != null) {
            return Set.of(folder);
        }
        return module.getDependencies()
                .stream()
                .filter(ValidationUtils::isModule)
                .map(dependency -> ValidationUtils.moduleOf(dependency.getCompiledOpenClass()))
                .filter(Objects::nonNull)
                .map(Linter::folderOf)
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Whether a module is a file of the project. A workbook compiled alone is a file of no project, so all are. */
    private static boolean isIn(XlsModuleOpenClass module, Set<Path> folders) {
        var folder = folderOf(module);
        return folders.isEmpty() || folder != null && folders.contains(folder);
    }

    /** The folder of the project a module is a file of, or {@code null} for a module of no project. */
    private static @Nullable Path folderOf(XlsModuleOpenClass module) {
        var info = module.getXlsMetaInfo();
        return info == null ? null : TableIds.projectFolderOf(info.getXlsModuleNode().getModule());
    }
}
