package org.openl.xls;

import org.openl.impl.DefaultCompileContext;
import org.openl.rules.table.properties.def.OpenLPropertyDefinitions;
import org.openl.rules.validation.DimensionalPropertyValidator;
import org.openl.rules.validation.GapOverlapValidator;
import org.openl.rules.validation.MethodUnreachableStatementValidator;
import org.openl.rules.validation.UniqueMethodParameterNamesValidator;

/**
 * The compile context of rules projects. It registers the validators of the tables and of their properties.
 */
public class RulesCompileContext extends DefaultCompileContext {

    public RulesCompileContext() {
        addValidator(new org.openl.rules.validation.UniquePropertyValueValidator("name"));
        addValidator(new org.openl.rules.validation.RegexpPropertyValidator("version", "regexp:([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})"));
        addValidator(new org.openl.rules.validation.ActivePropertyValidator());
        addValidator(new org.openl.rules.validation.UniquePropertyValueValidator("id"));
        addValidator(new org.openl.rules.validation.RegexpPropertyValidator("id", "regexp:([a-zA-Z_][a-zA-Z0-9_]*)"));
        addValidator(new org.openl.rules.validation.RegexpPropertyValidator("datatypePackage", OpenLPropertyDefinitions.JAVA_PACKAGE));
        addValidator(new org.openl.rules.validation.RegexpPropertyValidator("spreadsheetResultPackage", OpenLPropertyDefinitions.JAVA_PACKAGE));
        addValidator(new org.openl.rules.validation.RegexpPropertyValidator("precision", "regexp:(-?[0-9][0-9]?|([1-9][0-9]?)?sf)"));

        // implicit validators
        addValidator(new GapOverlapValidator());
        addValidator(new DimensionalPropertyValidator());
        addValidator(new UniqueMethodParameterNamesValidator());
        addValidator(MethodUnreachableStatementValidator.getInstance());
    }
}
