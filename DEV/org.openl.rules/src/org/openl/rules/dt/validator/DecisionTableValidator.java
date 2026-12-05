/**
 * Created Feb 7, 2007
 */
package org.openl.rules.dt.validator;

import java.util.Map;

import org.openl.rules.dt.IBaseCondition;
import org.openl.rules.dt.IDecisionTable;
import org.openl.rules.dt.type.domains.IDomainAdaptor;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;

/**
 * @author snshor
 */
public final class DecisionTableValidator {
    private DecisionTableValidator() {
    }

    public static DecisionTableValidationResult validateTable(IDecisionTable decisionTable,
                                                              Map<String, IDomainAdaptor> domains,
                                                              IOpenClass type) {

        var validatedObject = new DecisionTableValidatedObject(decisionTable, domains);
        var openl = ((XlsModuleOpenClass) type).getOpenl();

        return new ValidationAlgorithm(validatedObject, openl).validate();
    }

    /**
     * Provides unique name for Condition parameters
     */

    public static String getUniqueConditionParamName(IBaseCondition condition, String pname) {
        return condition.getName() + "_" + pname;
    }
}
