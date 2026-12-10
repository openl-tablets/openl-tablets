package org.openl.rules.calc;

import java.util.IdentityHashMap;

import lombok.AccessLevel;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.binding.exception.FieldNotFoundException;
import org.openl.binding.impl.CastToWiderType;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.component.ComponentBindingContext;
import org.openl.binding.impl.component.ComponentOpenClass;
import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.exception.OpenLCompilationException;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.calc.element.SpreadsheetCellField;
import org.openl.rules.calc.element.SpreadsheetRangeField;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.NullOpenClass;

public class SpreadsheetContext extends ComponentBindingContext {

    private final XlsModuleOpenClass xlsModuleOpenClass;

    public SpreadsheetContext(IBindingContext delegate,
                              SpreadsheetOpenClass type,
                              XlsModuleOpenClass xlsModuleOpenClass) {
        super(delegate, type);
        this.xlsModuleOpenClass = xlsModuleOpenClass;
    }

    @Override
    public IOpenField findRange(String namespace,
                                String rangeStartName,
                                String rangeEndName) throws OpenLCompilationException {

        String key = namespace + ":" + rangeStartName + ":" + rangeEndName;
        IOpenField fstart = findVar(namespace, rangeStartName, true);

        if (fstart == null) {
            throw new FieldNotFoundException("Cannot find range start: ", rangeStartName, null);
        }

        IOpenField fend = findVar(namespace, rangeEndName, true);

        if (fend == null) {
            throw new FieldNotFoundException("Cannot find range end: ", rangeEndName, null);
        }

        if (!(fstart instanceof SpreadsheetCellField)) {
            throw new FieldNotFoundException("Range start must point to the cell: ", rangeStartName, null);
        }

        if (!(fend instanceof SpreadsheetCellField)) {
            throw new FieldNotFoundException("Range end must point to the cell: ", rangeEndName, null);
        }

        int sx = ((SpreadsheetCellField) fstart).getCell().getColumnIndex();
        int ex = ((SpreadsheetCellField) fend).getCell().getColumnIndex();
        if (sx > ex) {
            int p = sx;
            sx = ex;
            ex = p;
        }

        int sy = ((SpreadsheetCellField) fstart).getCell().getRowIndex();
        int ey = ((SpreadsheetCellField) fend).getCell().getRowIndex();
        if (sy > ey) {
            int p = sy;
            sy = ey;
            ey = p;
        }

        int w = ex - sx + 1;
        int h = ey - sy + 1;

        RangeTypeCollector rangeTypeCollector = new RangeTypeCollector(fstart.getType());
        iterateThroughTheRange(sx, sy, w, h, rangeTypeCollector);
        IOpenClass rangeType = rangeTypeCollector.getRangeType();

        if (NullOpenClass.class.isAssignableFrom(rangeType.getClass())) {
            throw new OpenLCompilationException(
                    "Range %s:%s contains only undefined type values.".formatted(rangeStartName, rangeEndName));
        }

        CastsCollector castsCollector = new CastsCollector(rangeType, w, h);
        iterateThroughTheRange(sx, sy, w, h, castsCollector);

        if (castsCollector.isImplicitCastNotSupported() || rangeType.getInstanceClass() == null) {
            throw new OpenLCompilationException("Types in range %s:%s cannot be implicit casted to '%s'.".formatted(
                    rangeStartName,
                    rangeEndName,
                    rangeType.getDisplayName(0)));
        }

        return new SpreadsheetRangeField(key,
                rangeStartName + ":" + rangeEndName,
                sx,
                sy,
                ex,
                ey,
                rangeType,
                castsCollector.getCasts(),
                fstart.getDeclaringClass());
    }

    private void iterateThroughTheRange(int startColumn,
                                        int startRow,
                                        int columnsInRange,
                                        int rowsInRange,
                                        SpreadsheetFieldCollector collector) {
        ComponentOpenClass componentOpenClass = getComponentOpenClass();
        ComponentBindingContext componentBindingContext = this;
        while (componentOpenClass != null) {
            for (IOpenField f : componentOpenClass.getDeclaredFields()) {
                if (f instanceof SpreadsheetCellField field) {
                    int columnInRange = field.getCell().getColumnIndex() - startColumn;
                    int rowInRange = field.getCell().getRowIndex() - startRow;

                    if (columnInRange >= 0 && columnInRange < columnsInRange && rowInRange >= 0 && rowInRange < rowsInRange) {
                        collector.collect(columnInRange, rowInRange, field);
                    }
                }
            }
            if (componentBindingContext.getDelegate() instanceof ComponentBindingContext delegateContext) {
                componentBindingContext = delegateContext;
                componentOpenClass = componentBindingContext.getComponentOpenClass();
            } else {
                componentOpenClass = null;
            }
        }
    }

    private interface SpreadsheetFieldCollector {
        void collect(int columnInRange, int rowInRange, SpreadsheetCellField field);
    }

    private final class CastsCollector implements SpreadsheetFieldCollector {
        private final IOpenClass rangeType;
        @Getter(AccessLevel.PACKAGE)
        private final IOpenCast[][] casts;
        @Getter(AccessLevel.PACKAGE)
        private boolean implicitCastNotSupported;

        private CastsCollector(IOpenClass rangeType, int columnsInRange, int rowsInRange) {
            this.rangeType = rangeType;
            this.casts = new IOpenCast[columnsInRange][rowsInRange];
        }

        @Override
        public void collect(int columnInRange, int rowInRange, SpreadsheetCellField field) {
            if (casts[columnInRange][rowInRange] == null && !rangeType.equals(field.getType())) {
                casts[columnInRange][rowInRange] = getCast(field.getType(), rangeType);
                if (!casts[columnInRange][rowInRange].isImplicit()) {
                    casts[columnInRange][rowInRange] = null;
                }
                if (casts[columnInRange][rowInRange] == null) {
                    implicitCastNotSupported = true;
                }
            }
        }
    }

    private final class RangeTypeCollector implements SpreadsheetFieldCollector {
        @Getter(AccessLevel.PACKAGE)
        private IOpenClass rangeType;

        private RangeTypeCollector(IOpenClass initialRangeType) {
            this.rangeType = initialRangeType;
        }

        @Override
        public void collect(int columnInRange, int rowInRange, SpreadsheetCellField field) {
            rangeType = CastToWiderType.create(SpreadsheetContext.this, rangeType, field.getType()).getWiderType();
        }
    }

    /** Which modules depend on which, made when first needed: most contexts never ask. */
    private @Nullable IdentityHashMap<ModuleOpenClass, IdentityHashMap<ModuleOpenClass, Boolean>> cache;

    @Override
    protected boolean isComponentSpecificOpenClass(IOpenClass componentOpenClass) {
        if (cache == null) {
            cache = new IdentityHashMap<>();
        }
        return RulesModuleBindingContext
                .isComponentSpecificOpenClass(componentOpenClass, xlsModuleOpenClass, cache);
    }
}
