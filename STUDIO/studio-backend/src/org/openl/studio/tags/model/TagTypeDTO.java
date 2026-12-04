package org.openl.studio.tags.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonView;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;

import org.openl.studio.common.model.GenericView;

@Getter
@Setter
public class TagTypeDTO {

    @JsonView(GenericView.Full.class)
    @Parameter(description = "tags.tag-type.id.desc", required = true)
    private Long id;

    @JsonView({GenericView.CreateOrUpdate.class, GenericView.Full.class})
    @Parameter(description = "Tag type name", required = true)
    private String name;

    @JsonView({GenericView.CreateOrUpdate.class, GenericView.Full.class})
    private boolean extensible;

    @JsonView({GenericView.CreateOrUpdate.class, GenericView.Full.class})
    private boolean nullable;

    @JsonView(GenericView.Full.class)
    @Parameter(description = "Nested tags")
    private List<TagDTO> tags;
}
