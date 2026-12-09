package org.openl.rules.table.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.rules.enumeration.OriginsEnum;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.method.ITablePropertiesMethod;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;

/**
 * @author Yury Molchan
 */
class DimensionPropertiesMethodKeyTest {

    @Test
    void propertyThatIsNoDimensionOfTheProjectDoesNotChangeTheHash() {
        // the priority list of the project does not name the built-in dimension origin
        var definitions = PropertyDefinitions.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
                Map.of("source.properties", "", "priority.conf", "max source\n")));

        var base = key(definitions, "origin", OriginsEnum.Base);
        var deviation = key(definitions, "origin", OriginsEnum.Deviation);

        assertEquals(base, deviation);
        assertEquals(base.hashCode(), deviation.hashCode());
    }

    @Test
    void emptyValuesHaveTheSameHash() {
        var definitions = PropertyDefinitions.builtIn();

        var empty = key(definitions, "state", new UsStatesEnum[0]);
        var ofNull = key(definitions, "state", new UsStatesEnum[]{null});

        assertEquals(empty, ofNull);
        assertEquals(empty.hashCode(), ofNull.hashCode());
    }

    private static DimensionPropertiesMethodKey key(PropertyDefinitions definitions, String name, Object value) {
        var properties = new TableProperties();
        properties.useDefinitions(definitions);
        properties.setPropertyValue(name, value);
        var signature = mock(IMethodSignature.class);
        when(signature.getParameterTypes()).thenReturn(new IOpenClass[0]);
        var method = mock(IOpenMethod.class, withSettings().extraInterfaces(ITablePropertiesMethod.class));
        when(method.getName()).thenReturn("rate");
        when(method.getSignature()).thenReturn(signature);
        when(((ITablePropertiesMethod) method).getMethodProperties()).thenReturn(properties);
        when(((ITablePropertiesMethod) method).getProperties()).thenReturn(properties.getAllProperties());
        return new DimensionPropertiesMethodKey(method);
    }
}
