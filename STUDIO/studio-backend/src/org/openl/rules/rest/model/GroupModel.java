package org.openl.rules.rest.model;

import lombok.Getter;

@Getter
public class GroupModel {

    private String name;

    private GroupType type;

    public GroupModel setName(String name) {
        this.name = name;
        return this;
    }

    public GroupModel setType(GroupType type) {
        this.type = type;
        return this;
    }
}
