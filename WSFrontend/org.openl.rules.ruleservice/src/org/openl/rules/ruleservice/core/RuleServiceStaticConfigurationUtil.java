package org.openl.rules.ruleservice.core;

import lombok.Getter;

public final class RuleServiceStaticConfigurationUtil {

    private RuleServiceStaticConfigurationUtil() {
    }

    private static final int MAX_THREADS_FOR_COMPILE = 3;

    @Getter
    private static int maxThreadsForCompile = MAX_THREADS_FOR_COMPILE;

    public static void setMaxThreadsForCompile(int maxThreadsForCompile) {
        RuleServiceStaticConfigurationUtil.maxThreadsForCompile = maxThreadsForCompile;
    }
}
