package org.openl.source;

/**
 * A source holding a text to parse: the code of a cell, a part of a bigger text or a string given by a program.
 *
 * @author Yury Molchan
 */
public interface ITextSourceCodeModule extends IOpenSourceCodeModule {

    /**
     * Returns the text of the source.
     *
     * @return the text
     */
    String getCode();
}
