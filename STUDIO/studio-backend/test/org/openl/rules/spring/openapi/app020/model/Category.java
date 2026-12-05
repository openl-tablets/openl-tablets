package org.openl.rules.spring.openapi.app020.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

/**
 * Category
 */
@Getter
@Setter
public class Category {
    @JsonProperty("id")
    private Long id;

    @JsonProperty("name")
    private String name;
}
