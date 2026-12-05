package org.openl.rules.common.impl;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import lombok.Getter;
import lombok.RequiredArgsConstructor;


@RequiredArgsConstructor
public class RepositoryVersionInfoImpl implements Serializable {
    @Serial
    private static final long serialVersionUID = 5338481693656986251L;

    @Getter
    private final Date createdAt;
    @Getter
    private final String createdBy;

}
