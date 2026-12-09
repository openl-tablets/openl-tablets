package org.openl.types.impl;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
class ArrayFieldIndexTest {

    private static final JavaOpenClass PERSON = JavaOpenClass.getOpenClass(Person.class);

    @Test
    void findsTheElementPastANullElement() {
        var john = new Person("John", 1);
        var index = new ArrayFieldIndex(PERSON, PERSON.getField("name"));

        assertSame(john, index.getValue(new Person[]{null, john}, "John"));
    }

    @Test
    void findsTheElementPastAnElementWithoutAKey() {
        var john = new Person("John", 1);
        var index = new ArrayFieldIndex(PERSON, PERSON.getField("name"));

        assertSame(john, index.getValue(new Person[]{new Person(null, 2), john}, "John"));
    }

    @Test
    void findsAWholeNumberKeyByItsText() {
        var john = new Person("John", 12);
        var index = new ArrayFieldIndex(PERSON, PERSON.getField("id"));

        assertSame(john, index.getValue(new Person[]{new Person("Ann", 1), john}, "12"));
    }

    @Test
    void findsNothingByATextThatIsNoWholeNumber() {
        var index = new ArrayFieldIndex(PERSON, PERSON.getField("id"));

        assertNull(index.getValue(new Person[]{new Person("John", 12)}, "John"));
    }

    @Test
    void findsNothingByANullKey() {
        var index = new ArrayFieldIndex(PERSON, PERSON.getField("name"));

        assertNull(index.getValue(new Person[]{new Person(null, 1)}, null));
    }

    public static class Person {
        private final String name;
        private final int id;

        Person(String name, int id) {
            this.name = name;
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public int getId() {
            return id;
        }
    }
}
