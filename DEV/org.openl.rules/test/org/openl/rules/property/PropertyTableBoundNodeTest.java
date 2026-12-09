package org.openl.rules.property;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.openl.binding.IBindingContext;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.types.IDynamicObject;
import org.openl.types.IOpenField;

/**
 * @author Yury Molchan
 */
class PropertyTableBoundNodeTest {

    @Test
    void executionModeKeepsThePropertiesOfTheProject() {
        var definitions = PropertyDefinitions.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
                Map.of("channel.properties", "WEB=Web\n")));
        var properties = new TableProperties();
        properties.useDefinitions(definitions);
        properties.setPropertyValue("channel", new String[]{"WEB"});

        var tsn = mock(TableSyntaxNode.class);
        var node = new PropertyTableBoundNode(tsn);
        node.setTableName("salesProperties");
        node.setPropertiesInstance(properties);
        node.addTo(mock(XlsModuleOpenClass.class));
        var context = mock(IBindingContext.class);
        when(context.isExecutionMode()).thenReturn(true);
        node.removeDebugInformation(context);

        var field = ArgumentCaptor.forClass(IOpenField.class);
        verify(tsn).setMember(field.capture());
        var copy = (TableProperties) field.getValue().get(mock(IDynamicObject.class), null);
        assertSame(definitions, copy.getDefinitions());
        assertArrayEquals(new String[]{"WEB"}, (String[]) copy.getAllDimensionalProperties().get("channel"));
    }
}
