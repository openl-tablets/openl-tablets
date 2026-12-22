package org.openl.rules.lang.xls.types;

import java.util.List;

import lombok.Getter;
import lombok.Setter;

import org.openl.binding.impl.DataKeyUsage;
import org.openl.binding.impl.NodeUsage;
import org.openl.binding.impl.StringLiteralUsage;
import org.openl.types.IOpenClass;
import org.openl.util.CollectionUtils;

public class CellMetaInfo {
    private static final int MULTI = 1;
    private static final int RETURN_CELL = 1 << 1;

    private final IOpenClass domain;
    private int flags;
    @Getter
    @Setter
    private List<? extends NodeUsage> usedNodes;

    public CellMetaInfo(IOpenClass domain, boolean multiValue) {
        this(domain, multiValue, null);
    }

    public CellMetaInfo(IOpenClass domain, boolean multiValue, List<? extends NodeUsage> usedNodes) {
        this(domain, multiValue, usedNodes, false);
    }

    public CellMetaInfo(IOpenClass domain,
                        boolean multiValue,
                        List<? extends NodeUsage> usedNodes,
                        boolean returnHeader) {
        this.domain = domain;
        this.usedNodes = usedNodes;
        if (multiValue) {
            this.flags |= MULTI;
        }
        if (returnHeader) {
            this.flags |= RETURN_CELL;
        }
    }

    public boolean isReturnCell() {
        return (flags & RETURN_CELL) > 0;
    }

    public IOpenClass getDataType() {
        return domain;
    }

    public boolean isMultiValue() {
        return (flags & MULTI) > 0;
    }

    /**
     * Whether the cell refers to something the compiler resolved: a rule, a type, a field.
     *
     * <p>A text in quotes is no reference: it is told only so a screen can mark a key of a message. A key of a record
     * of a data table is no reference either: the cell holds a plain value, which only leads to the record.
     */
    public static boolean isCellContainsNodeUsages(CellMetaInfo metaInfo) {
        return metaInfo != null && CollectionUtils.isNotEmpty(metaInfo.getUsedNodes())
                && metaInfo.getUsedNodes()
                        .stream()
                        .anyMatch(usage -> !(usage instanceof StringLiteralUsage) && !(usage instanceof DataKeyUsage));
    }
}
