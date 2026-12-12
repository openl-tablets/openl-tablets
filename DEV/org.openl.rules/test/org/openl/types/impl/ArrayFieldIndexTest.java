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

    @Test
    void aLongArrayAskedOftenGivesTheElementsOfASearch() {
        var people = new Person[200];
        for (var i = 0; i < people.length; i++) {
            // every fifth key comes twice, and some elements are missing
            people[i] = i % 7 == 3 ? null : new Person("P" + (i % 5 == 0 ? i / 2 : i), i);
        }
        var index = new ArrayFieldIndex(PERSON, PERSON.getField("name"));
        for (var round = 0; round < 10; round++) {
            for (var i = 0; i < people.length; i++) {
                var name = "P" + i;
                Person first = null;
                for (var person : people) {
                    if (first == null && person != null && name.equals(person.name)) {
                        first = person;
                    }
                }
                assertSame(first, index.getValue(people, name), name);
            }
        }
        assertNull(index.getValue(people, "nobody"));
    }

    @Test
    void anElementPutAfterTheKeysAreMappedIsFound() {
        var people = new Person[40];
        for (var i = 0; i < people.length; i++) {
            people[i] = new Person("P" + i, i);
        }
        var index = new ArrayFieldIndex(PERSON, PERSON.getField("name"));
        for (var round = 0; round < 10; round++) {
            assertSame(people[30], index.getValue(people, "P30"));
        }
        var other = people[30];
        people[30] = new Person("New", 100);
        people[5] = other;

        assertSame(people[30], index.getValue(people, "New"));
        assertSame(other, index.getValue(people, "P30"));
        assertNull(index.getValue(people, "P5"));
        // another array is not answered by the keys of the first one
        assertNull(index.getValue(new Person[40], "P1"));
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
