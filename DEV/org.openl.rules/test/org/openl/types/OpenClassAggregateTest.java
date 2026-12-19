package org.openl.types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.domain.EnumDomain;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * {@link IOpenClass#isAggregate()} tells whether a value of a type holds elements.
 *
 * @author Yury Molchan
 */
class OpenClassAggregateTest {

    @ParameterizedTest
    @ValueSource(classes = {String[].class, int[][].class, List.class, Collection.class, Map.class})
    void isTrueForATypeThatHoldsElements(Class<?> type) {
        assertTrue(JavaOpenClass.getOpenClass(type).isAggregate());
    }

    @ParameterizedTest
    @ValueSource(classes = {String.class, int.class, Double.class, Object.class})
    void isFalseForATypeOfOneValue(Class<?> type) {
        assertFalse(JavaOpenClass.getOpenClass(type).isAggregate());
    }

    @ParameterizedTest
    @ValueSource(classes = {String[].class, List.class, Map.class, String.class, int.class, Object.class})
    void agreesWithTheAggregateInfoOfTheType(Class<?> type) {
        var openClass = JavaOpenClass.getOpenClass(type);

        assertEquals(openClass.getAggregateInfo().isAggregate(openClass), openClass.isAggregate());
    }

    @Test
    void isFalseForTheNullTypeAndForATypeWithoutAggregateInfo() {
        var noInfo = mock(IOpenClass.class, CALLS_REAL_METHODS);
        when(noInfo.getAggregateInfo()).thenReturn(null);

        assertFalse(noInfo.isAggregate());
        assertFalse(NullOpenClass.the.isAggregate());
    }

    @Test
    void followsTheAggregateInfoOfAVocabularyType() {
        var vocabulary = new DomainOpenClass("Colors",
                JavaOpenClass.STRING,
                new EnumDomain<>(new String[]{"red", "green"}),
                null,
                null);

        assertEquals(vocabulary.getAggregateInfo().isAggregate(vocabulary), vocabulary.isAggregate());
        assertEquals(vocabulary.getArrayType(1).getAggregateInfo().isAggregate(vocabulary.getArrayType(1)),
                vocabulary.getArrayType(1).isAggregate());
        assertTrue(vocabulary.getArrayType(1).isAggregate());
    }
}
