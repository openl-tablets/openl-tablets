package org.openl.rules.lang.xls;

import java.io.Reader;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

import org.jspecify.annotations.Nullable;

import org.openl.IOpenParser;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.ITextSourceCodeModule;
import org.openl.syntax.code.IParsedCode;
import org.openl.syntax.code.impl.ParsedCode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.grammar.IGrammar;
import org.openl.util.fast.FastStringReader;

/**
 * Default implementation of {@link IOpenParser}.
 *
 * @author snshor
 */
public class Parser implements IOpenParser {

    /** A parser keeps the buffers of the last text it read: one that read a longer text is not kept. */
    private static final int MAX_KEPT_TEXT = 4096;

    /**
     * The parser the last text was read by, waiting for the next one, whichever module that is of. A new parser
     * allocates eight kilobytes of tables before it reads a formula of a few characters; the one kept allocates them
     * once. A thread that finds none, as another thread is parsing with it, makes its own.
     */
    static final AtomicReference<@Nullable BExGrammarWithParsingHelp> SPARE = new AtomicReference<>();

    @Override
    public IParsedCode parseAsMethodBody(ITextSourceCodeModule source) {
        return parse(source, IGrammar::parseAsMethod);
    }

    @Override
    public IParsedCode parseAsMethodHeader(ITextSourceCodeModule source) {
        return parse(source, IGrammar::parseAsMethodHeader);
    }

    @Override
    public IParsedCode parseAsModule(IOpenSourceCodeModule source) {
        if (!(source instanceof ITextSourceCodeModule text)) {
            var error = SyntaxNodeExceptionUtils.createError("The source is not a text to parse.", source);
            return new ParsedCode(null, new SyntaxNodeException[]{error}, null);
        }
        return parse(text, IGrammar::parseAsModule);
    }

    @Override
    public IParsedCode parseAsType(ITextSourceCodeModule source) {
        return parse(source, IGrammar::parseAsType);
    }

    @Override
    public IParsedCode parseAsParameterDeclaration(ITextSourceCodeModule source) {
        return parse(source, IGrammar::parseAsParamDeclaration);
    }

    private IParsedCode parse(ITextSourceCodeModule source, BiConsumer<IGrammar, Reader> rule) {
        var kept = SPARE.getAndSet(null);
        var grammar = kept == null ? new BExGrammarWithParsingHelp() : kept;
        grammar.setModule(source);
        var text = new FastStringReader(source.getCode());
        rule.accept(grammar, text);

        var error = grammar.getError();
        SyntaxNodeException[] nonNullError = error == null ? SyntaxNodeException.EMPTY_ARRAY
                : new SyntaxNodeException[]{error};
        var parsed = new ParsedCode(grammar.getTopNode(), nonNullError, null);
        if (text.length() <= MAX_KEPT_TEXT) {
            grammar.release();
            SPARE.set(grammar);
        }
        return parsed;
    }
}
