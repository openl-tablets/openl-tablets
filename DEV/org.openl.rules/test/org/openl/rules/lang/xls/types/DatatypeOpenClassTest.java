package org.openl.rules.lang.xls.types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.classloader.OpenLClassLoader;
import org.openl.rules.datatype.gen.JavaBeanClassBuilder;
import org.openl.types.IOpenClass;
import org.openl.types.impl.ComponentTypeArrayOpenClass;

/**
 * @author DLiauchuk
 */
class DatatypeOpenClassTest {

    private static final String DEFAULT_PACKAGE = "default.test";
    private static final String DEFAULT_NAME = "DatatypeTest";
    private static final String ANY_URL = "file://hello";

    private IOpenClass from;

    private static DatatypeOpenClass buildDatatypeOpenClass(String name,
                                                            String packageName) throws ClassNotFoundException {
        var datatypeOpenClass = new DatatypeOpenClass(name, packageName);
        var classLoader = new OpenLClassLoader(Thread.currentThread().getContextClassLoader());
        var javaBeanClassBuilder = new JavaBeanClassBuilder(datatypeOpenClass.getJavaName());
        classLoader.addGeneratedClass(datatypeOpenClass.getJavaName(), javaBeanClassBuilder.byteCode());
        datatypeOpenClass.setInstanceClass(classLoader.loadClass(datatypeOpenClass.getJavaName()));
        return datatypeOpenClass;
    }

    @BeforeEach
    void setUp() throws ClassNotFoundException {
        from = new ComponentTypeArrayOpenClass(buildDatatypeOpenClass("MyType", "org.openl.generated.X"));
    }

    @Test
    void testEquals() throws ClassNotFoundException {
        DatatypeOpenClass doc1 = buildDatatypeOpenClass(DEFAULT_NAME, DEFAULT_PACKAGE);
        doc1.setMetaInfo(new DatatypeMetaInfo(DEFAULT_NAME, ANY_URL));

        DatatypeOpenClass doc2 = buildDatatypeOpenClass(DEFAULT_NAME, DEFAULT_PACKAGE);
        doc2.setInstanceClass(doc1.getInstanceClass());
        doc2.setMetaInfo(new DatatypeMetaInfo(DEFAULT_NAME, ANY_URL));

        DatatypeOpenClass doc3 = buildDatatypeOpenClass(DEFAULT_NAME, DEFAULT_PACKAGE);
        doc3.setInstanceClass(doc1.getInstanceClass());
        doc3.setMetaInfo(new DatatypeMetaInfo(DEFAULT_NAME, ANY_URL));
        // reflexive check
        //
        assertEquals(doc1, doc1);
        assertEquals(doc1.hashCode(), doc1.hashCode());

        // symmetric check
        //
        assertEquals(doc1, doc2);
        assertEquals(doc2, doc1);
        assertEquals(doc1.hashCode(), doc2.hashCode());

        // transitive check
        //
        assertEquals(doc1, doc2);
        assertEquals(doc2, doc3);
        assertEquals(doc3, doc1);

        // consistent check
        //
        assertEquals(doc1, doc2);
        assertEquals(doc1, doc2);
        assertEquals(doc1, doc2);

        // null check
        //
        assertNotEquals(null, doc1);

        DatatypeOpenClass doc4 = buildDatatypeOpenClass(DEFAULT_NAME, DEFAULT_PACKAGE + "suffix");
        assertNotEquals(doc1, doc4);
        assertNotEquals(doc4, doc1);
        assertNotEquals(doc1.hashCode(), doc4.hashCode());
    }

    @Test
    void testEquals_ComponentTypeArrayOpenClass_componentClassWithDiffPackages() throws ClassNotFoundException {
        var to = new ComponentTypeArrayOpenClass(buildDatatypeOpenClass("MyType", "org.openl.generated.Y"));
        assertNotEquals(from, to);
    }

    @Test
    void testEquals_ComponentTypeArrayOpenClass_componentClassWithSamePackages() throws ClassNotFoundException {
        DatatypeOpenClass datatypeOpenClass = buildDatatypeOpenClass("MyType", "org.openl.generated.X");
        var to = new ComponentTypeArrayOpenClass(datatypeOpenClass);
        assertNotEquals(from, to);
        datatypeOpenClass = buildDatatypeOpenClass("MyType", "org.openl.generated.X");
        datatypeOpenClass.setInstanceClass(from.getComponentClass().getInstanceClass());
        to = new ComponentTypeArrayOpenClass(datatypeOpenClass);
        assertEquals(from, to);
    }

    @Test
    void test_toString() {
        assertEquals("[Lorg.openl.generated.X.MyType;", from.toString());
    }

    /** A datatype whose object cannot be created tells why, instead of giving no object. */
    @Test
    void tellsWhyAnObjectCannotBeCreated() {
        var datatype = new DatatypeOpenClass("Kid", "org.openl.generated.X");
        datatype.setInstanceClass(Failing.class);

        var error = assertThrows(RuntimeException.class, () -> datatype.newInstance(null));

        assertEquals("no default values", error.getMessage());
    }

    /** A class whose constructor fails, as the parent class of a datatype may. */
    public static class Failing {
        public Failing() {
            throw new IllegalStateException("no default values");
        }
    }
}
