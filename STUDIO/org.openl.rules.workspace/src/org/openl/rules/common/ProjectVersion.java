package org.openl.rules.common;

import java.io.Serializable;

import org.openl.rules.common.impl.RepositoryVersionInfoImpl;

public interface ProjectVersion extends Serializable, CommonVersion {
    boolean isDeleted();

    RepositoryVersionInfoImpl getVersionInfo();
}
