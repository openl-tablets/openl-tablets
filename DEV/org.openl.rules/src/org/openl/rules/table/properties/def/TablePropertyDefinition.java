package org.openl.rules.table.properties.def;

import lombok.Getter;
import lombok.Setter;

import org.openl.message.Severity;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.table.constraints.Constraints;
import org.openl.rules.table.properties.expressions.match.MatchingExpression;
import org.openl.rules.table.properties.inherit.InheritanceLevel;
import org.openl.types.IOpenClass;

@Getter
@Setter
public class TablePropertyDefinition {

    private String displayName;
    private String name;
    private boolean primaryKey;
    private IOpenClass type;
    private String group;
    private boolean system;
    private String systemValueDescriptor;
    private SystemValuePolicy systemValuePolicy;
    private boolean dimensional;
    private String securityFilter;
    private XlsNodeTypes[] tableType;
    private String defaultValue;
    private Constraints constraints;
    private String format;
    private InheritanceLevel[] inheritanceLevel;
    private String description;
    private MatchingExpression expression;
    private Severity errorSeverity;
    /**
     * Why tables should not set the property any more; {@code null} for a property in use. {@link #DISABLED} tells a
     * property no table may set.
     */
    private String deprecation;

    /** The {@link #getDeprecation() deprecation} of a property of a dimension a project disabled. */
    public static final String DISABLED = "disabled";

    public enum SystemValuePolicy {
        IF_BLANK_ONLY,
        ON_EACH_EDIT
    }

}
