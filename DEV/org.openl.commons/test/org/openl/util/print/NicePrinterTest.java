package org.openl.util.print;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Objects;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class NicePrinterTest {

    @Test
    void printsEqualObjectsInFull() {
        var printed = NicePrinter.print(List.of(List.of(1), List.of(1)));

        assertFalse(printed.contains("id="), printed);
    }

    @Test
    void printsEqualBeansInFull() {
        var printed = printBean(List.of(new Bean("value1"), new Bean("value1")));

        assertEquals(2, printed.split("name=value1", -1).length - 1, printed);
    }

    @Test
    void printsAPropertyWhoseNameEndsClass() {
        var printed = printBean(new Ass("value1"));

        assertTrue(printed.contains("ass=value1"), printed);
    }

    private static String printBean(Object bean) {
        var printer = new NicePrinter();
        printer.print(bean, new BeanNicePrinterAdaptor());
        return printer.getBuffer().toString();
    }

    @RequiredArgsConstructor
    @Getter
    public static final class Bean {
        private final String name;

        @Override
        public boolean equals(Object o) {
            return o instanceof Bean bean && Objects.equals(name, bean.name);
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(name);
        }
    }

    @RequiredArgsConstructor
    @Getter
    public static final class Ass {
        private final String ass;
    }
}
