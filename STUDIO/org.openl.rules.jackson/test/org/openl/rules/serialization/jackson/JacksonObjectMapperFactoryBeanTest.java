package org.openl.rules.serialization.jackson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidTypeIdException;
import org.junit.jupiter.api.Test;

import org.openl.classloader.OpenLClassLoader;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.serialization.DefaultTypingMode;
import org.openl.rules.serialization.JacksonObjectMapperFactoryBean;

class JacksonObjectMapperFactoryBeanTest {

    @Test
    void testSpreadsheetResult() throws ClassNotFoundException, IOException {
        var bean = new JacksonObjectMapperFactoryBean();
        var objectMapper = bean.createJacksonObjectMapper();
        var value = new SpreadsheetResult();
        value.setResults(new Object[3][3]);
        value.setColumnNames(new String[3]);
        value.setRowNames(new String[3]);
        var text = objectMapper.writeValueAsString(value);
        var result = objectMapper.readValue(text, SpreadsheetResult.class);
        assertNotNull(result);
    }

    @Test
    void skipsAnAbsentOverrideClass() throws ClassNotFoundException {
        var bean = new JacksonObjectMapperFactoryBean();
        var overrideClasses = new HashSet<Class<?>>();
        overrideClasses.add(null);
        overrideClasses.add(IntRange.class);
        bean.setOverrideClasses(overrideClasses);

        assertNotNull(bean.createJacksonObjectMapper());
    }

    @Test
    void testRange() throws ClassNotFoundException, IOException {
        var bean = new JacksonObjectMapperFactoryBean();
        var objectMapper = bean.createJacksonObjectMapper();
        var text = objectMapper
                .writeValueAsString(new DoubleRange("(0; 1)"));
        var result = objectMapper.readValue(text, DoubleRange.class);
        assertNotNull(result);

        text = objectMapper.writeValueAsString(new IntRange(199, 299));
        var intRange = objectMapper.readValue(text, IntRange.class);
        assertNotNull(intRange);
        assertEquals(199, intRange.getMin());
        assertEquals(299, intRange.getMax());
    }

    @Test
    void testIRulesRuntimeContext() throws ClassNotFoundException, IOException {
        var context = new DefaultRulesRuntimeContext();
        var date = new Date();
        context.setCurrentDate(date);
        context.setLob("LOB");
        context.setLocale(Locale.FRANCE);
        var bean = new JacksonObjectMapperFactoryBean();
        var objectMapper = bean.createJacksonObjectMapper();
        var text = objectMapper.writeValueAsString(context);

        var iRulesRuntimeContext = objectMapper.readValue(text, IRulesRuntimeContext.class);

        assertEquals(date, iRulesRuntimeContext.getCurrentDate());
        assertEquals("LOB", iRulesRuntimeContext.getLob());
        assertEquals(Locale.FRANCE, iRulesRuntimeContext.getLocale());

        assertEquals("fr_FR", objectMapper.readTree(text).get("locale").asText());
    }

    public static class Wrapper {
        public Animal animal;
        public Animal[] animals;
        public Object[] arrayOfAnimals;
    }

    public static class Animal {
        public String name;
    }

    public static class Dog extends Animal {
    }

    public static class Cat extends Animal {
    }

    @Test
    void testOverrideTypesSmart() throws ClassNotFoundException, IOException {
        var bean = new JacksonObjectMapperFactoryBean();
        bean.setDefaultTypingMode(DefaultTypingMode.OBJECT_AND_NON_CONCRETE);
        bean.setPolymorphicTypeValidation(true);
        var overrideTypes = new HashSet<String>();
        overrideTypes.add(Animal.class.getName());
        overrideTypes.add(Dog.class.getName());
        overrideTypes.add(Cat.class.getName());
        bean.setOverrideTypes(overrideTypes);
        var wrapper = new Wrapper();
        wrapper.animal = new Dog();
        wrapper.animals = new Animal[]{new Dog()};
        wrapper.arrayOfAnimals = new Animal[]{new Dog()};
        var objectMapper = bean.createJacksonObjectMapper();
        var text = objectMapper.writeValueAsString(wrapper);
        var w = objectMapper.readValue(text, Wrapper.class);
        assertNotNull(w);
        assertInstanceOf(Dog.class, w.animal);
        assertNotNull(w.animals);
        assertEquals(1, w.animals.length);
        assertInstanceOf(Dog.class, w.animals[0]);
        assertNotNull(w.arrayOfAnimals);
        assertEquals(1, w.arrayOfAnimals.length);
        assertInstanceOf(Dog.class, w.arrayOfAnimals[0]);
    }

    @Test
    void testOverrideTypesEnable() throws ClassNotFoundException, IOException {
        var bean = new JacksonObjectMapperFactoryBean();
        bean.setDefaultTypingMode(DefaultTypingMode.OBJECT_AND_NON_CONCRETE);
        bean.setPolymorphicTypeValidation(true);
        var overrideTypes = new HashSet<String>();
        overrideTypes.add(Wrapper.class.getName());
        overrideTypes.add(Animal.class.getName());
        overrideTypes.add(Dog.class.getName());
        overrideTypes.add(Cat.class.getName());
        bean.setOverrideTypes(overrideTypes);
        var wrapper = new Wrapper();
        wrapper.animal = new Dog();
        wrapper.animals = new Animal[]{new Dog()};
        wrapper.arrayOfAnimals = new Animal[]{new Dog()};
        var objectMapper = bean.createJacksonObjectMapper();
        var text = objectMapper.writeValueAsString(wrapper);
        var w = objectMapper.readValue(text, Wrapper.class);
        assertNotNull(w);
        assertInstanceOf(Dog.class, w.animal);
        assertNotNull(w.animals);
        assertEquals(1, w.animals.length);
        assertInstanceOf(Dog.class, w.animals[0]);
        assertNotNull(w.arrayOfAnimals);
        assertEquals(1, w.arrayOfAnimals.length);
        assertInstanceOf(Dog.class, w.arrayOfAnimals[0]);
    }

    /** The object mappers of a class loader share the mix-in classes generated for its types. */
    @Test
    void reusesTheMixInClassesOfAClassLoader() throws Exception {
        try (var classLoader = new OpenLClassLoader(getClass().getClassLoader())) {
            var first = animalsMapper(classLoader, "@class");
            var second = animalsMapper(classLoader, "@class");
            var other = animalsMapper(classLoader, "@type");

            for (var type : List.of(Animal.class, Dog.class, Cat.class)) {
                assertNotNull(first.findMixInClassFor(type));
                assertSame(first.findMixInClassFor(type), second.findMixInClassFor(type));
                assertNotSame(first.findMixInClassFor(type), other.findMixInClassFor(type));
            }
            var wrapper = new Wrapper();
            wrapper.animal = new Cat();
            assertInstanceOf(Cat.class,
                    second.readValue(second.writeValueAsString(wrapper), Wrapper.class).animal);
            assertTrue(other.writeValueAsString(wrapper).contains("\"@type\""));
        }
    }

    private static ObjectMapper animalsMapper(ClassLoader classLoader, String typingPropertyName)
            throws ClassNotFoundException {
        var bean = new JacksonObjectMapperFactoryBean();
        bean.setClassLoader(classLoader);
        bean.setTypingPropertyName(typingPropertyName);
        bean.setPolymorphicTypeValidation(true);
        bean.setOverrideClasses(Set.of(Animal.class, Dog.class, Cat.class));
        return bean.createJacksonObjectMapper();
    }

    @Test
    void testOverrideTypesEnableMissedClass() {
        assertThrows(InvalidTypeIdException.class, () -> {
            var bean = new JacksonObjectMapperFactoryBean();
            bean.setDefaultTypingMode(DefaultTypingMode.NON_FINAL);
            bean.setPolymorphicTypeValidation(true);
            var overrideTypes = new HashSet<String>();
            overrideTypes.add(Animal.class.getName());
            overrideTypes.add(Dog.class.getName());
            overrideTypes.add(Cat.class.getName());
            bean.setOverrideTypes(overrideTypes);
            var wrapper = new Wrapper();
            wrapper.animal = new Dog();
            var objectMapper = bean.createJacksonObjectMapper();
            var text = objectMapper.writeValueAsString(wrapper).replace("$Wrapper", "$Wrapper1");
            objectMapper.readValue(text, Wrapper.class);
        });
    }
}
