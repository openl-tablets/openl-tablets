package org.openl.rules.validation;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.message.OpenLMessage;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory;
import org.openl.rules.table.xls.XlsUrlParser;

/** Compiles the projects of the tests of the linter checks and reads the messages the checks give. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class LintMessages {

    /** Compiles a project, with the projects of the workspace it depends on. */
    static CompiledOpenClass compile(Path project, @Nullable Path workspace, boolean executionMode) throws Exception {
        var builder = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>()
                .setExecutionMode(executionMode)
                .setProject(project.toString());
        if (workspace != null) {
            builder.setWorkspace(workspace.toString());
        }
        return builder.build().getCompiledOpenClass();
    }

    /** The messages of a check about the modules of the project that the given test accepts. */
    static List<OpenLMessage> check(LintCheck check, CompiledOpenClass compiled, Predicate<XlsModuleOpenClass> own) {
        return LintScope.of(compiled, own).map(check::check).orElse(List.of());
    }

    /** The texts of the messages, in the order of the alphabet. */
    static List<String> summaries(List<OpenLMessage> found) {
        return found.stream().map(OpenLMessage::getSummary).sorted().toList();
    }

    /** The first message whose text starts as given. */
    static OpenLMessage messageOf(List<OpenLMessage> messages, String summary) {
        return messages.stream().filter(message -> message.getSummary().startsWith(summary)).findFirst().orElseThrow();
    }

    /** The place of the first message whose text starts as given. */
    static XlsUrlParser location(List<OpenLMessage> messages, String summary) {
        return new XlsUrlParser(messageOf(messages, summary).getSourceLocation());
    }
}
