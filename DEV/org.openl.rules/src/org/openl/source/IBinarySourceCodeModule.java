package org.openl.source;

import java.io.InputStream;

/**
 * A source holding the bytes of a file, such as a workbook on a disk or behind a URL.
 *
 * @author Yury Molchan
 */
public interface IBinarySourceCodeModule extends IOpenSourceCodeModule {

    /**
     * Opens the content of the source for reading. The caller closes the stream.
     *
     * @return a new stream at the start of the content
     */
    InputStream getByteStream();
}
