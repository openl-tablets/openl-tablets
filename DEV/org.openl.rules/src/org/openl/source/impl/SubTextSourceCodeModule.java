/*
 * Created on Jan 13, 2004
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.source.impl;

import java.io.InputStream;
import java.io.Reader;
import java.util.Map;
import java.util.Objects;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.source.IOpenSourceCodeModule;
import org.openl.util.fast.FastStringReader;

/**
 * @author snshor
 * <p>
 * Contains substring of the base code between start and end positions. End position can have either positive or
 * negative values. If positive, it is the absolute end position from the beginning of the base code, if
 * negative it is the relative position from the end of the base code
 * @deprecated It will be removed without replacement.
 */
// The parser and binders still cut code fragments through this module; it has no replacement yet.
@SuppressWarnings("java:S1133")
@Deprecated(since = "5.23.10")
@RequiredArgsConstructor
public class SubTextSourceCodeModule implements IOpenSourceCodeModule {

    @Getter
    private final IOpenSourceCodeModule baseModule;
    @Getter
    private final int startPosition;
    private int endPosition;

    @Getter
    @Setter
    private Map<String, Object> params;

    public SubTextSourceCodeModule(IOpenSourceCodeModule baseModule, int startPosition, int endPosition) {
        this.baseModule = baseModule;
        this.startPosition = startPosition;
        this.endPosition = endPosition;
    }

    @Override
    public InputStream getByteStream() {
        return null;
    }

    @Override
    public Reader getCharacterStream() {
        return new FastStringReader(getCode());
    }

    @Override
    public String getCode() {
        // A text is cut only from a text, so the base module always has one
        var code = Objects.requireNonNull(baseModule.getCode(), "The base module has no text");

        int end = endPosition <= 0 ? code.length() + endPosition : endPosition;
        return code.substring(startPosition, end);
    }

    @Override
    public String getUri() {
        return baseModule.getUri();
    }

}
