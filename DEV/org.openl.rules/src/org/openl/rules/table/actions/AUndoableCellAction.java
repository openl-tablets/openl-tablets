package org.openl.rules.table.actions;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;

/**
 * @author snshor
 */
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class AUndoableCellAction implements IUndoableGridTableAction {

    @Getter
    private final int col;
    @Getter
    private final int row;
    protected final MetaInfoWriter metaInfoWriter;
}
