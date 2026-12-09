package org.openl.rules.repository.folder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

public interface FileAdaptor {

    boolean accept(Path path);

    InputStream apply(InputStream inputStream) throws IOException;
}
