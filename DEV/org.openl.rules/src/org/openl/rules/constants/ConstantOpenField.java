package org.openl.rules.constants;

import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenClass;
import org.openl.types.impl.AOpenField;
import org.openl.util.DateTool;
import org.openl.vm.IRuntimeEnv;

public class ConstantOpenField extends AOpenField {

    private @Nullable Object value;
    @Getter
    private String valueAsString;
    @Getter
    @Setter
    private IMemberMetaInfo memberMetaInfo;

    public ConstantOpenField() {
        super(null, null);
    }

    public ConstantOpenField(String name,
                             Object value,
                             String valueAsString,
                             IOpenClass type,
                             ModuleOpenClass declaringClass,
                             IMemberMetaInfo memberMetaInfo) {
        super(name, type, declaringClass);
        this.value = value;
        this.valueAsString = valueAsString;
        this.memberMetaInfo = memberMetaInfo;
    }

    /** Each read gives the caller its own copy of a date or an array of dates. */
    public @Nullable Object getValue() {
        return DateTool.copyDates(value);
    }

    public boolean isDateArray() {
        return DateTool.isDateArray(value);
    }

    /** Reads one element of a date array without copying the other elements. */
    public @Nullable Object getDateElement(@Nullable Integer index) {
        var dates = (Object[]) value;
        return index == null || index < 0 || index >= dates.length ? null : DateTool.copyDates(dates[index]);
    }

    @Override
    public @Nullable Object get(Object target, IRuntimeEnv env) {
        return getValue();
    }

    @Override
    public boolean isConst() {
        return true;
    }
}
