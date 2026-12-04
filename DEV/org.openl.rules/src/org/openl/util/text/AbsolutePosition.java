/*
 * Created on May 15, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.util.text;

import lombok.RequiredArgsConstructor;

/**
 * @author snshor
 */
@RequiredArgsConstructor
public class AbsolutePosition implements IPosition {
    private final int pos;

    @Override
    public int getAbsolutePosition(TextInfo info) {
        return pos;
    }

    @Override
    public int getColumn(TextInfo info) {
        var line = info.getLineIdx(pos);
        var start = info.getPosition(line);

        return pos - start + 1;
    }

    @Override
    public int getLine(TextInfo info) {
        return info.getLineIdx(pos);
    }

    @Override
    public String toString() {
        return String.valueOf(pos);
    }

}
