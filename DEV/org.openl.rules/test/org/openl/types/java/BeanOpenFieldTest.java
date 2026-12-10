package org.openl.types.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;

import org.junit.jupiter.api.Test;

import org.openl.types.IOpenField;

/**
 * Created by dl on 12/1/14.
 */
class BeanOpenFieldTest {

    @Test
    void testBeanJavaSpecification() {
        var fieldsMap = new HashMap<String, IOpenField>();
        BeanOpenField.collectFields(fieldsMap, BeanJavaSpecification.class);

        assertEquals(2, fieldsMap.size());
        assertTrue(fieldsMap.containsKey("fieldName"));
        assertTrue(fieldsMap.containsKey("flag"));
    }

    @Test
    void testBeanNONJavaSpecification() {
        var fieldsMap = new HashMap<String, IOpenField>();
        BeanOpenField.collectFields(fieldsMap, BeanNONJavaSpecification.class);

        assertEquals(2, fieldsMap.size());
        assertTrue(fieldsMap.containsKey("FieldName"));
        assertTrue(fieldsMap.containsKey("Flag"));
    }

    /** The field reads and writes the property through its getter and setter, however often it is called. */
    @Test
    void readsAndWritesThePropertyOnEveryCall() {
        var fieldsMap = new HashMap<String, IOpenField>();
        BeanOpenField.collectFields(fieldsMap, PublicBean.class);
        var name = fieldsMap.get("name");
        var count = fieldsMap.get("count");
        var bean = new PublicBean();

        for (var i = 0; i < 3 * MethodInvoker.HOT_CALLS; i++) {
            name.set(bean, "n" + i, null);
            count.set(bean, i, null);
            assertEquals("n" + i, name.get(bean, null));
            assertEquals(i, count.get(bean, null));
        }
        assertNull(name.get(null, null));
        assertEquals(0, count.get(null, null));
        assertThrows(RuntimeException.class, () -> count.set(bean, null, null));
    }

    public static class PublicBean {
        private String name;
        private int count;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public int getCount() {
            return count;
        }

        public void setCount(int count) {
            this.count = count;
        }
    }

    static class BeanJavaSpecification {
        private String fieldName;
        private boolean flag;

        public String getFieldName() {
            return fieldName;
        }

        public void setFieldName(String fieldName) {
            this.fieldName = fieldName;
        }

        public boolean isFlag() {
            return flag;
        }

        public void setFlag(boolean flag) {
            this.flag = flag;
        }
    }

    static class BeanNONJavaSpecification {
        // The name starts from the upper case
        // it is against java bean specification
        // See http://www.oracle.com/technetwork/java/javase/documentation/spec-136004.html
        // section 'Capitalization of inferred names'
        // OpenL allows properties started from the upper case
        //
        // The capitalized name is the subject of the test: it names the property of the bean.
        @SuppressWarnings("java:S116")
        private String FieldName;
        // The capitalized name is the subject of the test: it names the property of the bean.
        @SuppressWarnings("java:S116")
        private boolean Flag;

        public String getFieldName() {
            return FieldName;
        }

        public void setFieldName(String fieldName) {
            FieldName = fieldName;
        }

        public boolean isFlag() {
            return Flag;
        }

        public void setFlag(boolean flag) {
            Flag = flag;
        }
    }
}
