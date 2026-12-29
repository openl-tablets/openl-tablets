package org.openl.types.java;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class JavaEnumDomainTest {

    @Test
    void givesTheConstantsOfTheEnum() {
        var domain = new JavaEnumDomain(new JavaOpenEnum(TimeUnit.class));

        assertArrayEquals(TimeUnit.values(), (TimeUnit[]) domain.toArray(TimeUnit.class));
    }
}
