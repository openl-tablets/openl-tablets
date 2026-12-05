package org.openl.rules.repository.azure;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FileInfo {
    private String path;
    private String revision;
}
