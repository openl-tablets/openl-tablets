/*
 * Created on May 15, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.util.text;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * @author snshor
 */
@Getter
@RequiredArgsConstructor
public class TextInterval implements ILocation {

    private final IPosition start;
    private final IPosition end;

    @Override
    public boolean isTextLocation() {
        return true;
    }

    @Override
    public String toString() {
        return "[" + start + "," + end + "]";
    }
}
