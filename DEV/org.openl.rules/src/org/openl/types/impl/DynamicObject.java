/*
 * Created on Sep 23, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.impl;

import java.util.HashMap;
import java.util.Map;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.types.IDynamicObject;
import org.openl.types.IOpenClass;
import org.openl.util.print.NicePrinter;
import org.openl.util.print.NicePrinterAdaptor;

/**
 * @author snshor
 */
public class DynamicObject implements IDynamicObject {

    @Getter
    private IOpenClass type;

    /** The values of the fields, made with the first one: many objects, such as a rule of a table, get none. */
    private @Nullable HashMap<String, Object> fieldValues;

    /*
     * Added to support deployment of OpenL project as web services
     */

    public DynamicObject() {
    }

    public DynamicObject(IOpenClass type) {
        this.type = type;
    }

    public boolean containsField(String name) {
        return fieldValues != null && fieldValues.containsKey(name);
    }

    @Override
    public Object getFieldValue(String name) {
        return fieldValues == null ? null : fieldValues.get(name);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> getFieldValues() {
        return fieldValues == null ? new HashMap<>() : (HashMap<String, Object>) fieldValues.clone();
    }

    protected boolean isMyField(String name) {
        return type.getField(name) != null;
    }

    @Override
    public void setFieldValue(String name, Object value) {
        if (fieldValues == null) {
            fieldValues = new HashMap<>();
        }
        fieldValues.put(name, value);
    }

    @Override
    public String toString() {
        var printer = new NicePrinter();
        printer.print(this, new DONIcePrinterAdaptor());
        return printer.getBuffer().toString();
    }

    private static final class DONIcePrinterAdaptor extends NicePrinterAdaptor {

        @Override
        protected String getTypeName(Object obj) {
            if (obj instanceof DynamicObject object) {
                return object.getType().getName();
            }
            return super.getTypeName(obj);
        }

        @Override
        public void printObject(Object obj, int newID, NicePrinter printer) {
            if (obj instanceof IDynamicObject dobj) {
                printReference(dobj, newID, printer);
                printMap(dobj.getFieldValues(), null, printer);
                return;
            }

            super.printObject(obj, newID, printer);
        }
    }

}
