package org.openl.rules.serialization;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.NumberSerializers;

/**
 * Float type serializer for preventing output of the float point numbers in the scientific notation.
 *
 * @author Yury Molchan
 */
// The serializer extends the number serializer of Jackson, whose own hierarchy is that deep already.
@SuppressWarnings("java:S110")
class PlainFloatSerializer extends NumberSerializers.FloatSerializer {
    @Override
    public void serialize(Object value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        var number = (Float) value;
        if (Float.isFinite(number)) {
            gen.writeNumber(PlainNumbers.plain(value.toString()));
        } else {
            gen.writeNumber(number);
        }
    }
}
