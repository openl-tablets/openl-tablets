package org.openl.rules.dt;

import java.util.Objects;

import lombok.Getter;

import org.openl.rules.lang.xls.binding.DTColumnsDefinition;
import org.openl.rules.lang.xls.binding.DTColumnsDefinitionType;
import org.openl.types.IOpenClass;
import org.openl.types.impl.AOpenField;
import org.openl.util.StringUtils;
import org.openl.vm.IRuntimeEnv;

public class DTColumnsDefinitionField extends AOpenField {

    @Getter
    private final IOpenClass declaringClass;
    private final String title;
    @Getter
    private final DTColumnsDefinition dtColumnsDefinition;

    DTColumnsDefinitionField(String name,
                             IOpenClass type,
                             IOpenClass declaringClass,
                             DTColumnsDefinition dtColumnsDefinition,
                             String title) {
        super(Objects.requireNonNull(name, "name cannot be null"),
                Objects.requireNonNull(type, "type cannot be null"));
        this.declaringClass = Objects.requireNonNull(declaringClass, "declaringClass cannot be null");
        this.dtColumnsDefinition = Objects.requireNonNull(dtColumnsDefinition, "dtColumnsDefinition cannot be null");
        this.title = title;
    }

    @Override
    public String getDisplayName(int mode) {
        var sb = new StringBuilder();
        sb.append('\'').append(getName()).append('\'');
        if (!StringUtils.isEmpty(title)) {
            sb.append(" with column title '%s'".formatted(title));
        }
        sb.append(" in external ");
        if (dtColumnsDefinition.getType() == DTColumnsDefinitionType.RETURN) {
            sb.append("return");
        } else if (dtColumnsDefinition.getType() == DTColumnsDefinitionType.ACTION) {
            sb.append("action");
        } else if (dtColumnsDefinition.getType() == DTColumnsDefinitionType.CONDITION) {
            sb.append("condition");
        }
        sb.append(" table");
        if (!StringUtils.isEmpty(dtColumnsDefinition.getTableName())) {
            sb.append(" '").append(dtColumnsDefinition.getTableName()).append('\'');
        }
        return sb.toString();
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        throw new UnsupportedOperationException();
    }

}
