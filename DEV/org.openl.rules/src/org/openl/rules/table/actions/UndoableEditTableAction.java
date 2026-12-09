package org.openl.rules.table.actions;

import java.util.ArrayList;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.service.TableServiceException;
import org.openl.rules.service.TableServiceImpl;
import org.openl.rules.table.AGridTableDecorator;
import org.openl.rules.table.GridTableUtils;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.actions.GridRegionAction.ActionType;

/**
 * @author Andrei Astrouski
 */
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class UndoableEditTableAction implements IUndoableGridTableAction {

    public static final boolean COLUMNS = true;
    public static final boolean ROWS = false;
    public static final boolean INSERT = true;
    public static final boolean REMOVE = false;

    public static boolean isDecoratorTable(IGridTable table) {
        return table instanceof AGridTableDecorator;
    }

    public static IGridRegion getOriginalRegion(IGridTable table) {
        return GridTableUtils.getOriginalTable(table).getRegion();
    }

    /**
     * Creates actions that moves the table and executes these actions.
     *
     * @param table          Table to move.
     * @param metaInfoWriter Needed to save meta info changes
     */
    public static synchronized void moveTable(IGridTable table, MetaInfoWriter metaInfoWriter) {
        IGridRegion newRegion;
        try {
            newRegion = new TableServiceImpl(metaInfoWriter).moveTable(GridTableUtils.getOriginalTable(table));
        } catch (TableServiceException e) {
            throw new IllegalStateException(e);
        }
        setRegion(newRegion, table).doAction(table);
    }

    /**
     * After coping or moving the table we need to set new region destination of it
     *
     * @param newRegion New region of the table
     */
    private static IUndoableGridTableAction setRegion(IGridRegion newRegion, IGridTable table) {
        IGridRegion fullTableRegion = getOriginalRegion(table);
        var actions = new ArrayList<IUndoableGridTableAction>();
        var topOffset = newRegion.getTop() - fullTableRegion.getTop();
        var leftOffset = newRegion.getLeft() - fullTableRegion.getLeft();
        if (topOffset != 0) {
            actions.add(new GridRegionAction(fullTableRegion, ROWS, INSERT, ActionType.MOVE, topOffset));
            if (isDecoratorTable(table)) {
                actions.add(new GridRegionAction(table.getRegion(), ROWS, INSERT, ActionType.MOVE, topOffset));
            }
        }
        if (leftOffset != 0) {
            actions.add(new GridRegionAction(fullTableRegion, COLUMNS, INSERT, ActionType.MOVE, leftOffset));
            if (isDecoratorTable(table)) {
                actions.add(new GridRegionAction(table.getRegion(), COLUMNS, INSERT, ActionType.MOVE, leftOffset));
            }
        }
        return new UndoableCompositeAction(actions);
    }

}
