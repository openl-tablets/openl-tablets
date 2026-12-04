package org.openl.rules.datatype.binding;

import java.util.Date;

import lombok.Setter;

import org.openl.rules.table.GridRegion;
import org.openl.rules.table.ICell;
import org.openl.rules.table.ICellComment;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.ui.ICellFont;
import org.openl.rules.table.ui.ICellStyle;

@Setter
public class Cell implements ICell {

    private int row;
    private int column;

    private int width = 1;
    private int height = 1;

    private ICellStyle style;

    private Object objectValue;
    private String stringValue;

    private ICellFont font;

    private IGridRegion region;

    private String formula;

    private int type;

    private String uri;

    private ICellComment comment;

    @Override
    public int getAbsoluteColumn() {
        return getColumn();
    }

    @Override
    public int getAbsoluteRow() {
        return getRow();
    }

    @Override
    public IGridRegion getAbsoluteRegion() {
        var absoluteRegion = getRegion();
        if (absoluteRegion == null) {
            absoluteRegion = new GridRegion(row, column, row, column);
        }
        return absoluteRegion;
    }

    @Override
    public int getRow() {
        return row;
    }

    @Override
    public int getColumn() {
        return column;
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public ICellStyle getStyle() {
        return style;
    }

    @Override
    public Object getObjectValue() {
        return objectValue;
    }

    @Override
    public String getStringValue() {
        return stringValue;
    }

    @Override
    public ICellFont getFont() {
        return font;
    }

    @Override
    public IGridRegion getRegion() {
        return region;
    }

    @Override
    public String getFormula() {
        return formula;
    }

    @Override
    public int getType() {
        return type;
    }

    @Override
    public String getUri() {
        return uri;
    }

    @Override
    public Date getNativeDate() {
        throw new UnsupportedOperationException();
    }

    @Override
    public double getNativeNumber() {
        throw new UnsupportedOperationException();
    }

    @Override
    public int getNativeType() {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean hasNativeType() {
        return false;
    }

    @Override
    public ICellComment getComment() {
        return comment;
    }

    @Override
    public ICell getTopLeftCellFromRegion() {
        // TODO Auto-generated method stub
        return null;
    }
}
