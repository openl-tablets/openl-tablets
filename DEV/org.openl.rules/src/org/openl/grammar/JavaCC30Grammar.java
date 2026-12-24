/*
 * Created on May 14, 2003 Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.grammar;

import java.io.IOException;
import java.io.Reader;
import java.io.Serial;
import java.util.LinkedList;

import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.ISyntaxNode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.grammar.IGrammar;
import org.openl.syntax.impl.BinaryNode;
import org.openl.syntax.impl.CompositeLiteralNode;
import org.openl.syntax.impl.EmptyNode;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.syntax.impl.LiteralNode;
import org.openl.syntax.impl.NaryNode;
import org.openl.syntax.impl.UnaryNode;
import org.openl.util.fast.FastStringReader;
import org.openl.util.text.IPosition;
import org.openl.util.text.TextInterval;

/**
 * This class is the base for all JavaCC v3.0 and compatible grammars.
 *
 * @author snshor
 */
public abstract class JavaCC30Grammar implements IGrammar {
    protected SyntaxNodeException syntaxError;
    @Setter
    protected IOpenSourceCodeModule module;

    @Override
    public SyntaxNodeException getError() {
        return syntaxError;
    }

    @Override
    public void parseAsMethod(Reader r) {

        start(r);
        parseTopNode("method.body");
    }

    @Override
    public void parseAsMethodHeader(Reader r) {

        start(r);
        parseTopNode("method.header");
    }

    @Override
    public void parseAsModule(Reader r) {

        start(r);
        parseTopNode("module");
    }

    @Override
    public void parseAsType(Reader reader) {

        start(reader);
        parseTopNode("type");
    }

    @Override
    public void parseAsParamDeclaration(Reader reader) {

        start(reader);
        parseTopNode("param.declaration");
    }

    protected IPosition pos(int line, int col) {

        return new JavaCC30Position(line, col);
    }

    public abstract void parseTopNode(String rootType);

    // JavaCC generates this method in the parser it builds and fixes its name.
    @SuppressWarnings("java:S100")
    public abstract void ReInit(Reader r);

    /**
     * Starts reading a text. The buffers for a text of a known length are as long as the text: the parser of JavaCC
     * takes 4096 characters for any text, forty kilobytes for a formula of a few characters.
     */
    private void start(Reader reader) {
        // a parser that has read another text forgets what it found there
        syntaxError = null;
        stack.clear();
        if (reader instanceof FastStringReader text) {
            // one character more, so that the end of the text is met before the buffers are full
            reInit(new EndingReader(text), text.length() + 1);
        } else {
            ReInit(reader);
        }
    }

    /**
     * Reads a text and ends it with an exception that has no stack trace.
     *
     * <p>The character stream of JavaCC throws an {@link IOException} of its own when the reader tells the end of the
     * text, and fills in its stack trace, for every text parsed. An exception thrown by the reader goes the same way
     * through the parser and costs nothing.
     */
    @RequiredArgsConstructor
    private static final class EndingReader extends Reader {
        private static final IOException END = new IOException("The end of the text") {
            @Serial
            private static final long serialVersionUID = 1L;

            // One exception serves every text: a stack trace of the first one thrown would mislead
            @Override
            public synchronized Throwable fillInStackTrace() {
                return this;
            }
        };

        private final FastStringReader text;

        @Override
        public int read(char[] buffer, int offset, int length) throws IOException {
            var count = text.read(buffer, offset, length);
            if (count < 0) {
                throw END;
            }
            return count;
        }

        @Override
        public void close() {
            text.close();
        }
    }

    /**
     * Starts reading a text with buffers of the given size. They grow when the text is longer.
     */
    protected void reInit(Reader reader, int bufferSize) {
        ReInit(reader);
    }

    private final LinkedList<ISyntaxNode> stack = new LinkedList<>();

    /**
     * Lets go of the text it has read, of its nodes and of its error, so that the parser can wait for the next text
     * without keeping them in memory.
     */
    public void release() {
        syntaxError = null;
        module = null;
        stack.clear();
    }

    @Override
    public ISyntaxNode getTopNode() {
        switch (stack.size()) {
            case 0:
                return null;
            case 1:
                return pop();
            default:
                if (syntaxError != null) {
                    // it is OK to return, probably the application will check
                    // for errors
                    return pop();
                }

                // grammar problem???
                var node = pop();
                var module = node.getModule();
                syntaxError = SyntaxNodeExceptionUtils.createError(
                        "More than one syntax node on stack:\nSource:\n" + (module == null ? "" : module.getCode()),
                        null,
                        node);
                return node;
        }
    }

    public void bop(String type, TextInterval pos) {
        var right = pop();
        var left = pop();

        push(new BinaryNode(type, pos, left, right, module));
    }

    public void emptyStatement(String type, TextInterval pos) {
        push(new EmptyNode(type, pos, module));
    }

    public void identifier(String type, TextInterval pos, String image) {
        push(new IdentifierNode(type, pos, image, module));
    }

    public void literal(String type, TextInterval pos, String image) {
        push(new LiteralNode(type, pos, image.intern(), module));
    }

    public void literal(String type, TextInterval pos, int args) {
        push(new CompositeLiteralNode(type, pos, popN(args), module));
    }

    public void nop(String type, TextInterval pos, boolean[] args) {
        var n = args.length;

        ISyntaxNode[] nodes = new ISyntaxNode[n];

        for (var i = n - 1; i >= 0; --i) {
            nodes[i] = args[i] ? pop() : null;
        }

        push(new NaryNode(type, pos, nodes, module));
    }

    public void nop(String type, TextInterval pos, int args) {
        push(new NaryNode(type, pos, popN(args), module));
    }

    public void notImplemented(String type) {
        throw new IllegalStateException("'%s' is not implemented yet.".formatted(type));
    }

    public void uop(String type, TextInterval pos) {
        var left = pop();

        push(new UnaryNode(type, pos, left, module));
    }

    private void push(ISyntaxNode sn) {
        stack.push(sn);
    }

    private ISyntaxNode pop() {
        return stack.pop();
    }

    private ISyntaxNode[] popN(int n) {
        ISyntaxNode[] nodes = new ISyntaxNode[n];

        for (var i = 0; i < n; ++i) {
            nodes[n - 1 - i] = pop();
        }

        return nodes;
    }
}
