package org.openl.rules.calc;

import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import org.openl.rules.binding.RecursiveSpreadsheetMethodPreBindingException;
import org.openl.rules.table.Point;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

public class CustomSpreadsheetResultField extends ASpreadsheetField implements IOriginalDeclaredClassesOpenField {

    protected IOpenField field;
    /** The cell of this field in the result read last; the results of one spreadsheet have the same cells. */
    // A cell is an immutable record, replaced whole, so the volatile reference alone publishes it safely.
    @SuppressWarnings("java:S3077")
    private volatile @Nullable Cell cell;

    /**
     * The cell found before the last one. A test reads a field from the result of the table and from the expected
     * result in turns, and those two keep the cells in different maps.
     */
    @SuppressWarnings("java:S3077")
    private volatile @Nullable Cell cellBefore;

    public CustomSpreadsheetResultField(CustomSpreadsheetResultOpenClass declaringClass, IOpenField field) {
        super(declaringClass, field.getName(), null);
        this.field = Objects.requireNonNull(field, "field cannot be null");
    }

    public CustomSpreadsheetResultField(IOpenClass declaringClass, String name, IOpenClass type) {
        super(declaringClass, name, type);
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        if (field != null) {
            throw new IllegalStateException("Spreadsheet cell type is not resolved at compile time");
        }
        if (target == null) {
            return getType().nullObject();
        }
        var result = (SpreadsheetResult) target;
        var res = result.getClass() == SpreadsheetResult.class ? valueOf(result) : result.getFieldValue(getName());
        return processResult(res);
    }

    /**
     * The value of this field in a result, read from one of the two cells found before when the result shares its map
     * with the result that cell was found in.
     */
    private @Nullable Object valueOf(SpreadsheetResult result) {
        var coordinates = result.fieldsCoordinates();
        var known = cell;
        if (known == null || known.coordinates() != coordinates) {
            known = cellBefore;
        }
        if (known == null || known.coordinates() != coordinates) {
            known = new Cell(coordinates, coordinates.get(getName()));
            cellBefore = cell;
            cell = known;
        }
        var point = known.point();
        return point == null ? null : result.getValue(point.getRow(), point.getColumn());
    }

    /** The cell of this field in the results that share the given map of the fields. */
    private record Cell(Map<String, Point> coordinates, @Nullable Point point) {
    }

    @Override
    public IOpenClass getType() {
        if (field != null) {
            // Lazy initialization for cells level recursive compilation
            var source = field;
            try {
                var type = source.getType();
                if (source instanceof ASpreadsheetField cellField && !cellField.isTypeSettled()) {
                    return type;
                }
                setType(type);
                field = null;
            } catch (RecursiveSpreadsheetMethodPreBindingException e) {
                return JavaOpenClass.OBJECT;
            }
        }
        return super.getType();
    }

    @Override
    public IOpenClass[] getDeclaringClasses() {
        // Made when asked for: a large module keeps hundreds of thousands of these fields
        return new IOpenClass[]{getDeclaringClass()};
    }

    @Override
    public boolean isTypeSettled() {
        return field == null;
    }

    protected Object processResult(Object res) {
        var declaringClass = (CustomSpreadsheetResultOpenClass) Objects.requireNonNull(getDeclaringClass(),
                "The field has no declaring class");
        return declaringClass.getModule().getObjectToDataOpenCastConvertor().convert(res, getType());
    }

    @Override
    public void set(Object target, Object value, IRuntimeEnv env) {
        if (target != null) {
            ((SpreadsheetResult) target).setFieldValue(getName(), value);
        }
    }

}
