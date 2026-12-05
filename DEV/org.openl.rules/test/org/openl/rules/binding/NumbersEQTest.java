package org.openl.rules.binding;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.openl.rules.TestUtils;

/**
 * Testing following constructions working in rules: Double a = new Double(-10); Double b = new Double(-10); a==b; -
 * will be true
 *
 * @author DLiauchuk
 */
class NumbersEQTest {
    private static final String SRC = "test/rules/binding/NumbersEQTest.xls";
    private static Object instance;

    @BeforeAll
    static void init() {
        instance = TestUtils.create(SRC);
    }

    @Test
    void testNewDoubleEQ() {
        assertTrue(TestUtils.<Boolean>invoke(instance, "testDVEquals"));
    }

    @Test
    void testDoubleEQ() {
        assertTrue(TestUtils.<Boolean>invoke(instance, "testDDEquals"));
    }
}
