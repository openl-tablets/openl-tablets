/*
 * Created on Oct 13, 2003
 *
 * To change the template for this generated file go to
 * Window&gt;Preferences&gt;Java&gt;Code Generation&gt;Code and Comments
 */
package org.openl.source.impl;

import lombok.Getter;

import org.openl.source.ITextSourceCodeModule;

/**
 * @author snshor
 * @deprecated It will be removed without replacement.
 */
// Method tables still join their cell sources through this module; it has no replacement yet.
@SuppressWarnings("java:S1133")
@Deprecated(since = "5.23.10")
public class CompositeSourceCodeModule implements ITextSourceCodeModule {

    @Getter
    private final ITextSourceCodeModule[] modules;
    private String source;

    private final int[] modulesCount;

    public CompositeSourceCodeModule(ITextSourceCodeModule[] modules, String separator) {
        this.modules = modules;
        this.modulesCount = new int[modules.length];

        makeCode(separator);
    }

    private void makeCode(String separator) {
        var buf = new StringBuilder(100);

        for (var i = 0; i < modules.length; i++) {
            if (modules[i] == null) {
                continue;
            }

            var code = modules[i].getCode();
            modulesCount[i] = code.length() + separator.length();
            buf.append(code);
            buf.append(separator);
        }

        source = buf.toString();
    }

    @Override
    public String getCode() {
        return source;
    }

    @Override
    public String getUri() {
        for (var i = 0; i < modulesCount.length; i++) {
            if (modulesCount[i] > 0) {
                return modules[i].getUri();
            }
        }
        return null;
    }
}
