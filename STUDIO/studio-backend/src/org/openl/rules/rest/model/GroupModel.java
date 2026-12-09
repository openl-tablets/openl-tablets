package org.openl.rules.rest.model;

import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

@Getter
@Setter
@Accessors(chain = true)
public class GroupModel {

    private String name;

    private GroupType type;
}
