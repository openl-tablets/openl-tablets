package org.openl.rules.validation;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.openl.CompiledOpenClass;
import org.openl.dependency.CompiledDependency;
import org.openl.main.SourceCodeURLTool;
import org.openl.message.OpenLMessage;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.util.StringUtils;

/**
 * What the checks of the linter look at. It is found once for all checks.
 *
 * @param compiled the compiled module and the modules it depends on as modules
 * @param modules  the compiled modules that are of the project
 * @param errors   the errors of these modules that name a place in a file of the project
 */
record LintScope(List<XlsModuleOpenClass> compiled, List<XlsModuleOpenClass> modules, List<OpenLMessage> errors) {

    /**
     * The scope of a compiled project, or of one module of it with the modules it depends on.
     *
     * <p>A module that the test leaves out is not checked, and its errors stop nothing. Such a module is a module of
     * another project, which a module of this one depends on.
     *
     * @param checked whether a module is one of the project
     * @return the scope. Nothing while a module or a project that the compiled project depends on is not found or not
     *         loaded: what its tables use and which classes it gives are not known
     */
    static Optional<LintScope> of(CompiledOpenClass project, Predicate<XlsModuleOpenClass> checked) {
        if (lacksDependency(project)) {
            return Optional.empty();
        }
        var compiled = ValidationUtils.modulesOf(project.getOpenClassWithErrors(), ValidationUtils::isModule);
        var modules = compiled.stream().filter(checked).toList();
        return Optional.of(new LintScope(compiled, modules, placedErrorsOf(project, compiled, modules)));
    }

    /** Whether a dependency of the project, direct or through others, is not found or not loaded. */
    private static boolean lacksDependency(CompiledOpenClass project) {
        return ValidationUtils.modulesOf(project.getOpenClassWithErrors())
                .stream()
                .anyMatch(module -> module.isDependencyMissing() || module.getDependencies()
                        .stream()
                        .anyMatch(dependency -> ValidationUtils.moduleOf(dependency.getCompiledOpenClass()) == null));
    }

    /**
     * The errors of the checked modules that name a place in a file of the project.
     *
     * <p>Each checked module tells its own messages. A checked module can be the compiled project. It can also be a
     * module that a compiled module depends on as a module, such as a module a project of several compiles with. A
     * project it depends on tells its messages to itself, and so does a module left out of the check. An error of the
     * whole project, such as one of a check made after the compilation, names no place, or names no module.
     */
    private static List<OpenLMessage> placedErrorsOf(CompiledOpenClass project,
                                                     List<XlsModuleOpenClass> compiled,
                                                     List<XlsModuleOpenClass> checked) {
        var dependencies = compiled.stream()
                .flatMap(module -> module.getDependencies().stream())
                .filter(ValidationUtils::isModule)
                .map(CompiledDependency::getCompiledOpenClass);
        return Stream.concat(Stream.of(project), dependencies)
                .distinct()
                .filter(module -> checked.stream().anyMatch(own -> own == module.getOpenClassWithErrors()))
                .flatMap(module -> module.getMessages().stream())
                .filter(message -> message.isError() && hasPlace(message))
                .toList();
    }

    /** Whether a message names a place in a module of the project. */
    private static boolean hasPlace(OpenLMessage message) {
        var place = message.getSourceLocation();
        return StringUtils.isNotEmpty(place) && !SourceCodeURLTool.NO_MODULE.equals(place);
    }
}
