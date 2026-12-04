package org.openl.studio.tags.model;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TagDTO {

    @Parameter(description = "tags.tag.id.desc")
    private Long id;

    @Parameter(description = "Tag name")
    private String name;

    @Parameter(description = "Linked tag type ID")
    private Long tagTypeId;
}
