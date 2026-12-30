package org.openl.rules.lang.xls.types;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.engine.OpenLSystemProperties;
import org.openl.rules.calc.CustomSpreadsheetResultOpenClass;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.source.impl.URLSourceCodeModule;
import org.openl.types.IOpenClass;

/**
 * The bytecode of the classes generated for a datatype and for the result of a Spreadsheet is kept only when the
 * project is compiled to write these classes to files.
 *
 * @author Yury Molchan
 */
class GeneratedBytecodeKeptTest {

    @TempDir
    Path project;

    @Test
    void aLoadedProjectKeepsNoBytecode() throws IOException {
        var types = compile(Map.of());

        assertNull(datatype(types).getBytecode());
        var result = result(types);
        assertNotNull(result.getBeanClass());
        assertThrows(IllegalStateException.class, result::getBeanClassByteCode);
    }

    @Test
    void aProjectCompiledToWriteItsClassesKeepsTheirBytecode() throws IOException {
        var types = compile(Map.of(OpenLSystemProperties.GENERATED_BYTECODE_KEPT, true));

        var datatype = datatype(types);
        assertTrue(datatype.getBytecode().length > 0);
        assertNotNull(datatype.getInstanceClass());
        var result = result(types);
        assertThrows(IllegalStateException.class, result::getBeanClassByteCode);
        assertNotNull(result.getBeanClass());
        assertTrue(result.getBeanClassByteCode().length > 0);
        assertArrayEquals(result.getBeanClassByteCode(), result.getBeanClassByteCode());
    }

    @Test
    void theParameterIsOffUnlessItIsTrue() {
        assertFalse(OpenLSystemProperties.isGeneratedBytecodeKept(null));
        assertFalse(OpenLSystemProperties.isGeneratedBytecodeKept(Map.of()));
        assertFalse(OpenLSystemProperties
                .isGeneratedBytecodeKept(Map.of(OpenLSystemProperties.GENERATED_BYTECODE_KEPT, "false")));
        assertTrue(OpenLSystemProperties
                .isGeneratedBytecodeKept(Map.of(OpenLSystemProperties.GENERATED_BYTECODE_KEPT, "true")));
    }

    private Iterable<IOpenClass> compile(Map<String, Object> parameters) throws IOException {
        Files.writeString(project.resolve("policy.md"), """
            ---
            table: Datatype Policy
            ---

            | Type   | Name    |
            |--------|---------|
            | String | number  |
            | Double | premium |
            """);
        Files.writeString(project.resolve("calc.md"), """
            ---
            table: Spreadsheet SpreadsheetResult calc(Double a)
            ---

            | Step  | Formula |
            |-------|---------|
            | Base  | = a     |
            | Total | = $Base + 1.0 |
            """);
        var source = new URLSourceCodeModule(project.toString());
        var factory = new RulesEngineFactory<>(source);
        factory.setExternalParams(parameters);
        factory.setExecutionMode(true);
        return factory.getCompiledOpenClass().getOpenClass().getTypes();
    }

    private static DatatypeOpenClass datatype(Iterable<IOpenClass> types) {
        for (var type : types) {
            if (type instanceof DatatypeOpenClass datatype) {
                return datatype;
            }
        }
        throw new AssertionError("No datatype is compiled.");
    }

    private static CustomSpreadsheetResultOpenClass result(Iterable<IOpenClass> types) {
        for (var type : types) {
            if (type instanceof CustomSpreadsheetResultOpenClass result) {
                return result;
            }
        }
        throw new AssertionError("No result type of a Spreadsheet is compiled.");
    }
}
