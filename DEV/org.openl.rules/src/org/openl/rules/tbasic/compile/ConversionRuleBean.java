package org.openl.rules.tbasic.compile;

import java.util.List;

import lombok.Builder;
import lombok.Getter;
import lombok.Singular;

@Getter
@Builder
public class ConversionRuleBean {
    private String operation;
    private boolean multiLine;
    @Singular
    private List<ConversionRuleStep> convertionSteps;

    public static class ConversionRuleBeanBuilder {
        public ConversionRuleBeanBuilder step(String type, String param1, String param2, String label, String debug) {
            return convertionStep(new ConversionRuleStep(type, param1, param2, label, debug));
        }
    }
}
