/*
 * Created on May 9, 2003 Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.source;

/**
 * A source of rules: what every source can tell, whatever it holds.
 *
 * <p>
 * A source names itself with a URI, which the errors and the editors use to find the place again.
 * </p>
 *
 * <p>
 * The content is read through the type that fits it. A source of a text, such as the code of a cell, is an
 * {@link ITextSourceCodeModule}. A source of a file, such as a workbook, is an {@link IBinarySourceCodeModule}. A
 * source that is neither, such as a sheet of a workbook or the generated module joining other modules, implements
 * this interface alone.
 * </p>
 *
 * @author snshor
 */
public interface IOpenSourceCodeModule {

    String getUri();

    default String getFileUri() {
        return getUri();
    }
}
