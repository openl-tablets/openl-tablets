package org.openl.rules.serialization;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.jsontype.TypeSerializer;
import com.fasterxml.jackson.databind.ser.std.NumberSerializers;

/**
 * Double type serializer for preventing output of the float point numbers in the scientific notation.
 *
 * @author Yury Molchan
 */
// The serializer extends the number serializer of Jackson, whose own hierarchy is that deep already.
@SuppressWarnings("java:S110")
class PlainDoubleSerializer extends NumberSerializers.DoubleSerializer {
    public PlainDoubleSerializer(Class<?> cls) {
        super(cls);
    }

    @Override
    public void serialize(Object value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        var number = (Double) value;
        if (Double.isFinite(number)) {
            gen.writeNumber(PlainNumbers.plain(value.toString()));
        } else {
            gen.writeNumber(number);
        }
    }

    @Override
    public void serializeWithType(Object value,
                                  JsonGenerator gen,
                                  SerializerProvider serializers,
                                  TypeSerializer typeSer) throws IOException {
        var number = (Double) value;
        if (Double.isFinite(number)) {
            serialize(value, gen, serializers);
        } else {
            var typeIdDef = typeSer.writeTypePrefix(gen,
                    typeSer.typeId(value, JsonToken.VALUE_NUMBER_FLOAT));
            serialize(value, gen, serializers);
            typeSer.writeTypeSuffix(gen, typeIdDef);
        }
    }
}
