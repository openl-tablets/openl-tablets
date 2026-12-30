/*
 * Created on May 12, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.syntax;

import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.ITextSourceCodeModule;
import org.openl.util.text.ILocation;

/**
 * @author snshor
 */
public interface ISyntaxNode {

    ISyntaxNode getChild(int i);

    IOpenSourceCodeModule getModule();

    int getNumberOfChildren();

    ISyntaxNode getParent();

    ILocation getSourceLocation();

    /**
     * Returns the text the node was parsed from.
     *
     * <p>
     * Every node of an expression, a header or a cell has one. The node of a workbook, a sheet or a table has none:
     * its source is read through {@link #getModule()}.
     * </p>
     *
     * @return the text
     * @throws IllegalStateException when the node was parsed from no text
     */
    default ITextSourceCodeModule getTextModule() {
        if (getModule() instanceof ITextSourceCodeModule text) {
            return text;
        }
        throw new IllegalStateException("The node of type '%s' is parsed from no text.".formatted(getType()));
    }

    /**
     * Returns the part of the text the node covers.
     *
     * @return the text of the node alone
     */
    ITextSourceCodeModule getSourceCodeModule();

    String getType();

    default String getText() {
        return null;
    }

    void print(int i, StringBuilder buf);

    void setParent(ISyntaxNode node);

    ISyntaxNode[] EMPTY = {};

}
