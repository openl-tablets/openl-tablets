package org.openl.rules.repository.azure;

import java.util.Date;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AzureCommit {
    @JsonIgnore
    private String version;
    @JsonIgnore
    private String path;

    private String author;
    private String comment;
    private List<FileInfo> files;
    private boolean deleted;
    private Date modifiedAt;
}
