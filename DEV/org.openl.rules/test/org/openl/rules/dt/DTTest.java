package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.TestUtils;

class DTTest {
    private static Object instance;

    @BeforeAll
    static void init() {
        instance = TestUtils.create("test/rules/dt/DTTest.xlsx");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Greeting",
            "Greeting1",
            "Greeting2",
            "Greeting3",
            "Greeting4",
            "Greeting6",
            "GreetingTwoRet2"})
    void greeting(String table) {
        Object result = TestUtils.invoke(instance, table, 0);
        assertEquals("Good Morning, World!", result);
        result = TestUtils.invoke(instance, table, 11);
        assertEquals("Good Morning, World!", result);
        result = TestUtils.invoke(instance, table, 12);
        assertEquals("Good Afternoon, World!", result);
        result = TestUtils.invoke(instance, table, 15);
        assertEquals("Good Afternoon, World!", result);
        result = TestUtils.invoke(instance, table, 17);
        assertEquals("Good Afternoon, World!", result);
        result = TestUtils.invoke(instance, table, 18);
        assertEquals("Good Evening, World!", result);
        result = TestUtils.invoke(instance, table, 20);
        assertEquals("Good Evening, World!", result);
        result = TestUtils.invoke(instance, table, 21);
        assertEquals("Good Evening, World!", result);
        result = TestUtils.invoke(instance, table, 22);
        assertEquals("Good Night, World!", result);
        result = TestUtils.invoke(instance, table, 23);
        assertEquals("Good Night, World!", result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Greeting7", "Greeting8", "Greeting9", "GreetingTwoRet3"})
    void greeting7(String table) {
        String[] result = TestUtils.invoke(instance, table, 0);
        assertArrayEquals(new String[]{"Good Morning, World!", "Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 11);
        assertArrayEquals(new String[]{"Good Morning, World!", "Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 12);
        assertArrayEquals(new String[]{"Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 15);
        assertArrayEquals(new String[]{"Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 17);
        assertArrayEquals(new String[]{"Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 18);
        assertArrayEquals(new String[]{"Good Evening, World!"}, result);
        result = TestUtils.invoke(instance, table, 20);
        assertArrayEquals(new String[]{"Good Evening, World!"}, result);
        result = TestUtils.invoke(instance, table, 21);
        assertArrayEquals(new String[]{"Good Evening, World!"}, result);
        result = TestUtils.invoke(instance, table, 22);
        assertArrayEquals(new String[]{"Good Evening, World!", "Good Night, World!"}, result);
        result = TestUtils.invoke(instance, table, 23);
        assertArrayEquals(new String[]{"Good Evening, World!", "Good Night, World!"}, result);
    }

    @Test
    void greeting70() {
        String result = TestUtils.invoke(instance, "Greeting70", 0);
        assertEquals("Good Evening", result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Greeting10", "Greeting11"})
    void greeting10(String table) {
        Object[] result = TestUtils.invoke(instance, table, 0);
        assertArrayEquals(new String[]{"Good Morning, World!", "Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 11);
        assertArrayEquals(new String[]{"Good Morning, World!", "Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 12);
        assertArrayEquals(new String[]{"Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 15);
        assertArrayEquals(new String[]{"Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 17);
        assertArrayEquals(new String[]{"Good Afternoon, World!"}, result);
        result = TestUtils.invoke(instance, table, 18);
        assertArrayEquals(new String[]{"Good Evening, World!"}, result);
        result = TestUtils.invoke(instance, table, 20);
        assertArrayEquals(new String[]{"Good Evening, World!"}, result);
        result = TestUtils.invoke(instance, table, 21);
        assertArrayEquals(new String[]{"Good Evening, World!"}, result);
        result = TestUtils.invoke(instance, table, 22);
        assertArrayEquals(new String[]{"Good Evening, World!", "Good Night, World!"}, result);
        result = TestUtils.invoke(instance, table, 23);
        assertArrayEquals(new String[]{"Good Evening, World!", "Good Night, World!"}, result);
    }

    private static Collection<Object> buildCollection(Object... values) {
        var ret = new ArrayList<>();
        Collections.addAll(ret, values);
        return ret;
    }

    private static Set<Object> buildSet(Object... values) {
        var ret = new HashSet<>();
        Collections.addAll(ret, values);
        return ret;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Greeting12",
            "Greeting15",
            "Greeting20",
            "Greeting21",
            "Greeting22",
            "Greeting23",
            "Greeting14",
            "Greeting13"})
    void greeting12(String table) {
        Collection result = TestUtils.invoke(instance, table, 0);
        assertEquals(buildCollection("Good Morning, World!", "Good Afternoon, World!"), result);
        result = TestUtils.invoke(instance, table, 11);
        assertEquals(buildCollection("Good Morning, World!", "Good Afternoon, World!"), result);
        result = TestUtils.invoke(instance, table, 12);
        assertEquals(buildCollection("Good Afternoon, World!"), result);
        result = TestUtils.invoke(instance, table, 15);
        assertEquals(buildCollection("Good Afternoon, World!"), result);
        result = TestUtils.invoke(instance, table, 17);
        assertEquals(buildCollection("Good Afternoon, World!"), result);
        result = TestUtils.invoke(instance, table, 18);
        assertEquals(buildCollection("Good Evening, World!"), result);
        result = TestUtils.invoke(instance, table, 20);
        assertEquals(buildCollection("Good Evening, World!"), result);
        result = TestUtils.invoke(instance, table, 21);
        assertEquals(buildCollection("Good Evening, World!"), result);
        result = TestUtils.invoke(instance, table, 22);
        assertEquals(buildCollection("Good Evening, World!", "Good Night, World!"), result);
        result = TestUtils.invoke(instance, table, 23);
        assertEquals(buildCollection("Good Evening, World!", "Good Night, World!"), result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Greeting16", "Greeting17", "Greeting18", "Greeting19"})
    void greeting16(String table) {
        Set result = TestUtils.invoke(instance, table, 0);
        assertEquals(buildSet("Good Morning, World!"), result);
        result = TestUtils.invoke(instance, table, 11);
        assertEquals(buildSet("Good Morning, World!"), result);
        result = TestUtils.invoke(instance, table, 12);
        assertEquals(buildSet("Good Morning, World!"), result);
        result = TestUtils.invoke(instance, table, 15);
        assertEquals(buildSet("Good Morning, World!"), result);
        result = TestUtils.invoke(instance, table, 17);
        assertEquals(buildSet("Good Morning, World!"), result);
        result = TestUtils.invoke(instance, table, 18);
        assertEquals(buildSet("Good Evening, World!"), result);
        result = TestUtils.invoke(instance, table, 20);
        assertEquals(buildSet("Good Evening, World!"), result);
        result = TestUtils.invoke(instance, table, 21);
        assertEquals(buildSet("Good Evening, World!"), result);
        result = TestUtils.invoke(instance, table, 22);
        assertEquals(buildSet("Good Evening, World!", "Good Night, World!"), result);
        result = TestUtils.invoke(instance, table, 23);
        assertEquals(buildSet("Good Evening, World!", "Good Night, World!"), result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DriverPremium1", "DriverPremiumTwoRet1", "DriverPremium2", "DriverPremium3"})
    void driverPremium1(String table) {
        Object result = TestUtils.invoke(instance, table, "Young Driver", "Married");
        assertEquals(Double.valueOf(700), result);
        result = TestUtils.invoke(instance, table, "Young Driver", "Single");
        assertEquals(Double.valueOf(720), result);
        result = TestUtils.invoke(instance, table, "Senior Driver", "Married");
        assertEquals(Double.valueOf(300), result);
        result = TestUtils.invoke(instance, table, "Senior Driver", "Single");
        assertEquals(Double.valueOf(350), result);
        result = TestUtils.invoke(instance, table, "Standard Driver", "");
        assertEquals(Double.valueOf(500), result);
        result = TestUtils.invoke(instance, table, "", "");
        assertNull(result);
    }

    @Test
    void driverPremium102() {
        Object result = TestUtils.invoke(instance, "DriverPremium102", "Young Driver", "Married");
        assertEquals("R1: 700", result);
        result = TestUtils.invoke(instance, "DriverPremium102", "Young Driver", "Single");
        assertEquals("R2: 720", result);
        result = TestUtils.invoke(instance, "DriverPremium102", "Senior Driver", "Married");
        assertEquals("R3: 300", result);
        result = TestUtils.invoke(instance, "DriverPremium102", "Senior Driver", "Single");
        assertEquals("R4: 350", result);
        result = TestUtils.invoke(instance, "DriverPremium102", "Standard Driver", "");
        assertEquals("R5: 500", result);
        result = TestUtils.invoke(instance, "DriverPremium102", "", "");
        assertNull(result);
    }

    @Test
    void driverPremium7() {
        Object result = TestUtils.invoke(instance, "DriverPremium7", "Married", "Young Driver");
        assertEquals(Double.valueOf(700), result);
        result = TestUtils.invoke(instance, "DriverPremium7", "Single", "Young Driver");
        assertEquals(Double.valueOf(720), result);
        result = TestUtils.invoke(instance, "DriverPremium7", "Married", "Senior Driver");
        assertEquals(Double.valueOf(300), result);
        result = TestUtils.invoke(instance, "DriverPremium7", "Single", "Senior Driver");
        assertEquals(Double.valueOf(350), result);
        result = TestUtils.invoke(instance, "DriverPremium7", "", "Standard Driver");
        assertEquals(Double.valueOf(500), result);
        result = TestUtils.invoke(instance, "DriverPremium7", "", "");
        assertNull(result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DriverPremium4", "DriverPremium5"})
    void driverPremium4(String table) {
        Object result = TestUtils.invoke(instance, table, "Young Driver", "Married");
        assertEquals(Double.valueOf(700), result);
        result = TestUtils.invoke(instance, table, "Young Driver", "Single");
        assertEquals(Double.valueOf(720), result);
        result = TestUtils.invoke(instance, table, "Senior Driver", "Married");
        assertEquals(Double.valueOf(300), result);
        result = TestUtils.invoke(instance, table, "Senior Driver", "Single");
        assertEquals(Double.valueOf(350), result);
        result = TestUtils.invoke(instance, table, "Standard Driver", "Single");
        assertEquals(Double.valueOf(500), result);
        result = TestUtils.invoke(instance, table, "Standard Driver", "Married");
        assertEquals(Double.valueOf(500), result);
        result = TestUtils.invoke(instance, table, "", "");
        assertNull(result);
    }

    @Test
    void driverPremium6() {
        Object result = TestUtils.invoke(instance, "DriverPremium6", "Young Driver", "Married", "");
        assertEquals(Double.valueOf(700), result);
        result = TestUtils.invoke(instance, "DriverPremium6", "Young Driver", "Single", "");
        assertEquals(Double.valueOf(720), result);
        result = TestUtils.invoke(instance, "DriverPremium6", "Senior Driver", "Married", "");
        assertEquals(Double.valueOf(300), result);
        result = TestUtils.invoke(instance, "DriverPremium6", "Senior Driver", "Single", "");
        assertEquals(Double.valueOf(350), result);
        result = TestUtils.invoke(instance, "DriverPremium6", "Standard Driver", "Single", "");
        assertEquals(Double.valueOf(500), result);
        result = TestUtils.invoke(instance, "DriverPremium6", "Standard Driver", "Married", "");
        assertEquals(Double.valueOf(500), result);
        result = TestUtils.invoke(instance, "DriverPremium6", "", "", "");
        assertNull(result);
    }

    @Test
    void driverPremium8() {
        Object result = TestUtils.invoke(instance, "DriverPremium8", "Married", "Young Driver", "");
        assertEquals(Double.valueOf(700), result);
        result = TestUtils.invoke(instance, "DriverPremium8", "Single", "Young Driver", "");
        assertEquals(Double.valueOf(720), result);
        result = TestUtils.invoke(instance, "DriverPremium8", "Married", "Senior Driver", "");
        assertEquals(Double.valueOf(300), result);
        result = TestUtils.invoke(instance, "DriverPremium8", "Single", "Senior Driver", "");
        assertEquals(Double.valueOf(350), result);
        result = TestUtils.invoke(instance, "DriverPremium8", "Single", "Standard Driver", "");
        assertEquals(Double.valueOf(500), result);
        result = TestUtils.invoke(instance, "DriverPremium8", "Married", "Standard Driver", "");
        assertEquals(Double.valueOf(500), result);
        result = TestUtils.invoke(instance, "DriverPremium8", "", "", "");
        assertNull(result);
    }

    @Test
    void carPrice() {
        Object result = TestUtils.invoke(instance, "CarPrice", "USA", "BMW", "Z4 sDRIVE35i");
        assertEquals(Double.valueOf(55150), result);
        result = TestUtils.invoke(instance, "CarPrice", "Belarus", "Porche", "911 Carrera 4");
        assertEquals(Double.valueOf(130030), result);
        result = TestUtils.invoke(instance, "CarPrice", "", "", "");
        assertNull(result);
    }

    @Test
    void carPrice2() {
        Object result = TestUtils.invoke(instance, "CarPrice2", "USA", "BMW", "Z4 sDRIVE35i", "");
        assertEquals(Double.valueOf(55150), result);
        result = TestUtils.invoke(instance, "CarPrice2", "Belarus", "Porche", "911 Carrera 4", "");
        assertEquals(Double.valueOf(130030), result);
        result = TestUtils.invoke(instance, "CarPrice2", "", "", "", "");
        assertNull(result);
    }

    @Test
    void carPrice3() {
        Object result = TestUtils.invoke(instance, "CarPrice3", "BMW", "Z4 sDRIVE35i", "USA", "");
        assertEquals(Double.valueOf(55150), result);
        result = TestUtils.invoke(instance, "CarPrice3", "Porche", "911 Carrera 4", "Belarus", "");
        assertEquals(Double.valueOf(130030), result);
        result = TestUtils.invoke(instance, "CarPrice3", "", "", "", "");
        assertNull(result);
    }

    @Test
    void greeting102() {
        Object result = TestUtils.invoke(instance, "Greeting102", 0);
        assertEquals("Good Morning, World! ruleNumber:1", result);
        result = TestUtils.invoke(instance, "Greeting102", 11);
        assertEquals("Good Morning, World! ruleNumber:1", result);
        result = TestUtils.invoke(instance, "Greeting102", 12);
        assertEquals("Good Afternoon, World! ruleNumber:2", result);
        result = TestUtils.invoke(instance, "Greeting102", 15);
        assertEquals("Good Afternoon, World! ruleNumber:2", result);
        result = TestUtils.invoke(instance, "Greeting102", 17);
        assertEquals("Good Afternoon, World! ruleNumber:2", result);
        result = TestUtils.invoke(instance, "Greeting102", 18);
        assertEquals("Good Evening, World! ruleNumber:3", result);
        result = TestUtils.invoke(instance, "Greeting102", 20);
        assertEquals("Good Evening, World! ruleNumber:3", result);
        result = TestUtils.invoke(instance, "Greeting102", 21);
        assertEquals("Good Evening, World! ruleNumber:3", result);
        result = TestUtils.invoke(instance, "Greeting102", 22);
        assertEquals("Good Night, World! ruleNumber:4", result);
        result = TestUtils.invoke(instance, "Greeting102", 23);
        assertEquals("Good Night, World! ruleNumber:4", result);
    }
}
