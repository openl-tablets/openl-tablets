package org.openl.rules.table.ui;

/**
 * @author DLiauchuk
 */
public interface ICellFont {

    short[] getFontColor();

    String getName();

    boolean isBold();

    boolean isItalic();

    boolean isStrikeout();

    boolean isUnderlined();

}
