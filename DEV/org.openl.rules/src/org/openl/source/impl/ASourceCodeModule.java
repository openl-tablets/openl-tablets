/*
 * Created on Dec 2, 2004
 *
 * Developed by OpenRules, Inc. 2003,2004
 */
package org.openl.source.impl;

import org.openl.source.IBinarySourceCodeModule;

/**
 * A source of a file, named by the URI of the file.
 *
 * @author snshor
 */
public abstract class ASourceCodeModule implements IBinarySourceCodeModule {

    protected String uri;

    @Override
    public synchronized String getUri() {

        if (uri == null) {
            uri = makeUri();
        }
        return uri;
    }

    protected abstract String makeUri();
}
