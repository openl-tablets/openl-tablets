package org.openl.rules.lang.xls;

import java.io.Reader;
import java.util.function.BiConsumer;

import org.openl.IOpenParser;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.code.IParsedCode;
import org.openl.syntax.code.impl.ParsedCode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.grammar.IGrammar;

/**
 * Default implementation of {@link IOpenParser}.
 *
 * @author snshor
 */
public class Parser implements IOpenParser {

    @Override
    public IParsedCode parseAsMethodBody(IOpenSourceCodeModule source) {
        return parse(source, IGrammar::parseAsMethod);
    }

    @Override
    public IParsedCode parseAsMethodHeader(IOpenSourceCodeModule source) {
        return parse(source, IGrammar::parseAsMethodHeader);
    }

    @Override
    public IParsedCode parseAsModule(IOpenSourceCodeModule source) {
        return parse(source, IGrammar::parseAsModule);
    }

    @Override
    public IParsedCode parseAsType(IOpenSourceCodeModule source) {
        return parse(source, IGrammar::parseAsType);
    }

    @Override
    public IParsedCode parseAsParameterDeclaration(IOpenSourceCodeModule source) {
        return parse(source, IGrammar::parseAsParamDeclaration);
    }

    private static IParsedCode parse(IOpenSourceCodeModule source, BiConsumer<IGrammar, Reader> rule) {
        IGrammar grammar = new BExGrammarWithParsingHelp();
        grammar.setModule(source);
        rule.accept(grammar, source.getCharacterStream());

        var error = grammar.getError();
        SyntaxNodeException[] nonNullError = error == null ? SyntaxNodeException.EMPTY_ARRAY
                : new SyntaxNodeException[]{error};
        return new ParsedCode(grammar.getTopNode(), nonNullError, null);
    }
}
