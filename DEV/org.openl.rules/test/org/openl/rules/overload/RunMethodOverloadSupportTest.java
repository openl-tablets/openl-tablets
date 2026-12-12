package org.openl.rules.overload;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import org.openl.rules.TestUtils;
import org.openl.rules.testmethod.TestUnitsResults;

class RunMethodOverloadSupportTest {

    @Test
    void testMethodOverloadSupport() {
        ITestI instance = TestUtils.create("test/rules/overload/RunMethodOverloadSupport.xls", ITestI.class);
        var result = instance.driverRiskTest();
        assertEquals(4, result.getNumberOfTestUnits());
        assertEquals(0, result.getNumberOfFailures());
    }

    public interface ITestI {
        TestUnitsResults driverRiskTest();
    }
}
