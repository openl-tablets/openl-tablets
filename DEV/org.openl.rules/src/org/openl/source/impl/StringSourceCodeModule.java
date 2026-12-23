/*
 * Created on Oct 6, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.source.impl;

import java.util.Objects;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.source.ITextSourceCodeModule;

/**
 * A text given as a string: the text of a cell, an expression built by a program, or a part cut from another text.
 *
 * <p>
 * A part remembers the text it is cut from and where it starts there. So a place in the part is found again in the
 * cell the whole text is written in.
 * </p>
 *
 * @author snshor
 */
@Getter
public class StringSourceCodeModule implements ITextSourceCodeModule {

    private final String code;
    private final String uri;

    /**
     * The text this one is cut from, or {@code null} when it is a text of its own.
     */
    private final @Nullable ITextSourceCodeModule baseModule;

    /**
     * Where this text starts in the text it is cut from; zero for a text of its own.
     */
    private final int startPosition;

    public StringSourceCodeModule(String code, String uri) {
        this.code = code;
        this.uri = uri;
        this.baseModule = null;
        this.startPosition = 0;
    }

    /**
     * Cuts the text from a position to the end of another text.
     */
    public StringSourceCodeModule(ITextSourceCodeModule baseModule, int startPosition) {
        this(baseModule, startPosition, 0);
    }

    /**
     * Cuts a part of another text.
     *
     * @param endPosition the position after the last character of the part. Zero or a negative value counts from the
     *                    end of the text
     */
    public StringSourceCodeModule(ITextSourceCodeModule baseModule, int startPosition, int endPosition) {
        // A text is cut only from a text, so the base module always has one
        var text = Objects.requireNonNull(baseModule.getCode(), "The base module has no text");
        this.code = text.substring(startPosition, endPosition <= 0 ? text.length() + endPosition : endPosition);
        this.uri = null;
        this.baseModule = baseModule;
        this.startPosition = startPosition;
    }

    /**
     * Returns the URI of the text. A part has the URI of the text it is cut from.
     */
    @Override
    public String getUri() {
        return baseModule == null ? uri : baseModule.getUri();
    }
}
