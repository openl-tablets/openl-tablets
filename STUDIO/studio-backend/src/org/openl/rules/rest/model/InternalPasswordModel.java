package org.openl.rules.rest.model;

import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

@Setter
@Accessors(chain = true)
public class InternalPasswordModel {

    @Getter
    private String password;
}
