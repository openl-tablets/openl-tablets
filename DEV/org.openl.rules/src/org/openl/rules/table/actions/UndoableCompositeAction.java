/**
 * Created Feb 17, 2007
 */
package org.openl.rules.table.actions;

import java.util.List;

import lombok.RequiredArgsConstructor;

import org.openl.rules.table.IGridTable;

/**
 * @author snshor
 */
@RequiredArgsConstructor
public class UndoableCompositeAction implements IUndoableGridTableAction {

    private final List<IUndoableGridTableAction> actions;

    @Override
    public void doAction(IGridTable table) {
        for (IUndoableGridTableAction action : actions) {
            action.doAction(table);
        }
    }

}
