package org.openl.rules.dt;

import java.util.List;

import org.openl.OpenL;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.AsWrittenBindingContext;
import org.openl.engine.OpenLManager;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.java.JavaOpenClass;

public class Expr {

    public static final JavaOpenClass EXPR_JAVA_OPEN_CLASS = JavaOpenClass.getOpenClass(Expr.class);

    public static final Expr NULL_EXPR = new Expr(null);

    private final AST ast;

    public Expr(IBoundNode boundNode) {
        this.ast = new AST(boundNode);
    }

    /**
     * The expression of a compiled method as its author wrote it. The method runs with its constants computed, so it
     * is bound once more with nothing computed for the code that reads the expression.
     *
     * @param asWritten the context the method was bound in, set to bind the expressions as they are written
     */
    public static Expr asWritten(CompositeMethod method, OpenL openl, AsWrittenBindingContext asWritten) {
        var compiled = method.getMethodBodyBoundNode();
        CompositeMethod written;
        List<SyntaxNodeException> errors;
        asWritten.pushErrors();
        asWritten.pushMessages();
        try {
            written = OpenLManager
                    .makeMethod(openl, compiled.getSyntaxNode().getTextModule(), method.getHeader(), asWritten);
        } finally {
            asWritten.popMessages();
            errors = asWritten.popErrors();
        }
        var body = written.getMethodBodyBoundNode();
        return new Expr(errors.isEmpty() && body != null ? body : compiled);
    }

    public String getTextValue() {
        return ast.getCode(ast.getBoundNode());
    }

    public AST getAST() {
        return ast;
    }
}
