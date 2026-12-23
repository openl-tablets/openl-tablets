package org.openl.xls;

import org.openl.IOpenParser;
import org.openl.excel.grid.SequentialXlsLoader;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.ITextSourceCodeModule;
import org.openl.syntax.code.IParsedCode;
import org.openl.syntax.code.impl.ParsedCode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;

public class Parser implements IOpenParser {

    @Override
    public IParsedCode parseAsMethodBody(ITextSourceCodeModule source) {
        return getNotSupportedCode(source, "a Method Body");
    }

    @Override
    public IParsedCode parseAsMethodHeader(ITextSourceCodeModule source) {
        return getNotSupportedCode(source, "a Method Header");
    }

    @Override
    public IParsedCode parseAsType(ITextSourceCodeModule source) {
        return getNotSupportedCode(source, "a Type");
    }

    @Override
    public IParsedCode parseAsParameterDeclaration(ITextSourceCodeModule source) {
        return getNotSupportedCode(source, "a param declaration");
    }

    protected IParsedCode getNotSupportedCode(ITextSourceCodeModule source, String sourceType) {
        var message = "The source cannot be parsed as %s".formatted(sourceType);
        return getInvalidCode(message, source);
    }

    protected IParsedCode getInvalidCode(String message, ITextSourceCodeModule source) {
        SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(message, source);
        SyntaxNodeException[] errors = {error};

        return new ParsedCode(null, errors, null);
    }

    @Override
    public IParsedCode parseAsModule(IOpenSourceCodeModule source) {
        return new SequentialXlsLoader().parse(source);
    }
}
