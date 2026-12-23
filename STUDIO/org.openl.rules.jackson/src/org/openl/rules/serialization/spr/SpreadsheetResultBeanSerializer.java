package org.openl.rules.serialization.spr;

import java.io.IOException;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializer;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.databind.ser.std.BeanSerializerBase;
import org.jspecify.annotations.Nullable;

import org.openl.rules.calc.SpreadsheetCell;
import org.openl.rules.calc.SpreadsheetResultBean;
import org.openl.rules.calc.SpreadsheetResultBeanClass;

/**
 * Writes the bean of a spreadsheet result by reading the properties that have values only.
 *
 * <p>The bean of any spreadsheet result has a property for every cell of every spreadsheet of a module, thousands of
 * them in a large project, and values for the cells of one spreadsheet. Reading every property to find it empty takes
 * far longer than writing the values.
 *
 * <p>The output is the one of the bean serializer of Jackson: the same properties, in the same order. A property that
 * is written when it is empty is always read, and so is one that is no cell. The bean serializer of Jackson does the
 * whole work for a bean that has values for half of its properties or more, and for a view.
 *
 * @author Yury Molchan
 */
public final class SpreadsheetResultBeanSerializer extends BeanSerializer {

    // Made from the properties when the first bean is written, after Jackson has resolved them.
    @SuppressWarnings("java:S3077")
    private transient volatile @Nullable Plan plan;

    private SpreadsheetResultBeanSerializer(BeanSerializerBase source) {
        super(source);
    }

    /**
     * The modifier that gives this serializer to the beans of spreadsheet results.
     */
    public static BeanSerializerModifier modifier() {
        return new BeanSerializerModifier() {
            @Override
            public JsonSerializer<?> modifySerializer(SerializationConfig config,
                                                      BeanDescription beanDesc,
                                                      JsonSerializer<?> serializer) {
                return serializer.getClass() == BeanSerializer.class
                        && beanDesc.getBeanClass().isAnnotationPresent(SpreadsheetResultBeanClass.class)
                                ? new SpreadsheetResultBeanSerializer((BeanSerializer) serializer)
                                : serializer;
            }
        };
    }

    @Override
    protected void serializeFields(Object bean, JsonGenerator gen, SerializerProvider provider) throws IOException {
        var filled = bean instanceof SpreadsheetResultBean generated ? generated.filledCells() : null;
        var view = _filteredProps != null && provider.getActiveView() != null;
        if (filled == null || view || filled.size() * 2 >= _props.length) {
            super.serializeFields(bean, gen, provider);
            return;
        }
        var toWrite = plan().propertiesOf(filled);
        var index = -1;
        try {
            for (index = toWrite.nextSetBit(0); index >= 0; index = toWrite.nextSetBit(index + 1)) {
                _props[index].serializeAsField(bean, gen, provider);
            }
        } catch (Exception e) {
            // As the bean serializer of Jackson does: the failure names the property it happened in
            wrapAndThrow(provider, e, bean, _props[index].getName());
        }
    }

    private Plan plan() {
        var known = plan;
        if (known == null) {
            known = Plan.of(_props);
            plan = known;
        }
        return known;
    }

    /**
     * Which properties of a bean class are read for a bean.
     *
     * @param always the indexes of the properties read for every bean
     * @param byCell the index of a property that is read only when its cell has a value, by the name of the cell
     */
    private record Plan(BitSet always, Map<String, Integer> byCell) {

        private static Plan of(BeanPropertyWriter[] properties) {
            var always = new BitSet(properties.length);
            var byCell = HashMap.<String, Integer>newHashMap(properties.length);
            for (var index = 0; index < properties.length; index++) {
                var property = properties[index];
                var cell = property == null ? null : property.getAnnotation(SpreadsheetCell.class);
                if (cell != null && property.willSuppressNulls() && !property.hasNullSerializer()) {
                    byCell.put(cell.cell(), index);
                } else if (property != null) {
                    always.set(index);
                }
            }
            return new Plan(always, byCell);
        }

        private BitSet propertiesOf(Iterable<String> filledCells) {
            var properties = (BitSet) always.clone();
            for (var cell : filledCells) {
                var index = byCell.get(cell);
                if (index != null) {
                    properties.set(index);
                }
            }
            return properties;
        }
    }
}
