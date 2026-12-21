package org.openl.message;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.main.SourceCodeURLTool;
import org.openl.source.SourceRange;
import org.openl.syntax.ISyntaxNode;

/**
 * A message of the linter: a check of what the tables of a project mean, made once the whole project is compiled.
 *
 * <p>The rules compile and run as they are written. Such a message only points at something to tidy up, such as a
 * field no table uses. It is an information message, or a warning when the linter is sure that the project does not
 * need what the message is about. A linter never tells an error.
 *
 * <p>It tells the place it is about as the place stood when the check ran, and keeps nothing of the compilation. A
 * message may be kept until the next check, while the project compiles again.
 */
@Getter
public final class OpenLLintMessage extends OpenLMessage {

    private final String sourceLocation;
    private final @Nullable SourceRange sourceRange;
    /**
     * The source of the module the message is about. The place can be in another file, such as a workbook that the
     * module includes.
     */
    private final @Nullable String moduleSource;

    /**
     * A message of the given severity about the given place.
     *
     * @param severity     an information message or a warning
     * @param moduleSource the source of the module the message is about, {@code null} for a module of no source
     */
    public OpenLLintMessage(String summary, Severity severity, ISyntaxNode source, @Nullable String moduleSource) {
        super(summary, severity);
        this.moduleSource = moduleSource;
        var module = source.getModule();
        this.sourceLocation = SourceCodeURLTool.makeSourceLocationURL(source.getSourceLocation(), module);
        this.sourceRange = module == null ? null : SourceCodeURLTool.rangeOf(source.getSourceLocation(), module);
    }
}
