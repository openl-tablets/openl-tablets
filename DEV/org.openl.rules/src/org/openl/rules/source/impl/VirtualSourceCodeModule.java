package org.openl.rules.source.impl;

import org.openl.source.IOpenSourceCodeModule;

/**
 * The source of a module that has no file: it only joins other modules through its dependencies.
 *
 * <p>
 * It holds no content, so it is neither a text nor a file. Its workbook is an empty one made in memory.
 * </p>
 *
 * @deprecated It will be removed without replacement.
 */
// Multi-module and dependency compilation still use this module as their source; it has no replacement yet.
@SuppressWarnings("java:S1133")
@Deprecated(since = "5.23.10")
public class VirtualSourceCodeModule implements IOpenSourceCodeModule {

    public static final String SOURCE_URI = "<virtual_uri>";

    @Override
    public String getUri() {
        return SOURCE_URI;
    }
}
