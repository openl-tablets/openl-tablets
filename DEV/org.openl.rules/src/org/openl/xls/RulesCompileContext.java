package org.openl.xls;

import java.util.List;

import org.openl.impl.DefaultCompileContext;
import org.openl.rules.table.properties.def.OpenLPropertyDefinitions;
import org.openl.rules.validation.ActivePropertyValidator;
import org.openl.rules.validation.DimensionalPropertyValidator;
import org.openl.rules.validation.GapOverlapValidator;
import org.openl.rules.validation.MethodUnreachableStatementValidator;
import org.openl.rules.validation.RegexpPropertyValidator;
import org.openl.rules.validation.TablesValidator;
import org.openl.rules.validation.UniqueMethodParameterNamesValidator;
import org.openl.rules.validation.UniquePropertyValueValidator;
import org.openl.validation.IOpenLValidator;

/**
 * The compile context of rules projects. It registers the validators of the tables and of their properties.
 *
 * <p>The validators keep nothing of the modules they check, so all the contexts share them. The validators of the
 * tables run together: the tables of a module are collected once for all of them.
 */
public class RulesCompileContext extends DefaultCompileContext {

    private static final List<IOpenLValidator> VALIDATORS = List.of(
            TablesValidator.together(new UniquePropertyValueValidator("name"),
                    new RegexpPropertyValidator("version", "regexp:([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})"),
                    new ActivePropertyValidator(),
                    new UniquePropertyValueValidator("id"),
                    new RegexpPropertyValidator("id", "regexp:([a-zA-Z_][a-zA-Z0-9_]*)"),
                    new RegexpPropertyValidator("datatypePackage", OpenLPropertyDefinitions.JAVA_PACKAGE),
                    new RegexpPropertyValidator("spreadsheetResultPackage", OpenLPropertyDefinitions.JAVA_PACKAGE),
                    new RegexpPropertyValidator("precision", "regexp:(-?[0-9][0-9]?|([1-9][0-9]?)?sf)"),
                    // implicit validators
                    new GapOverlapValidator()),
            new DimensionalPropertyValidator(),
            new UniqueMethodParameterNamesValidator(),
            MethodUnreachableStatementValidator.getInstance());

    public RulesCompileContext() {
        VALIDATORS.forEach(this::addValidator);
    }
}
