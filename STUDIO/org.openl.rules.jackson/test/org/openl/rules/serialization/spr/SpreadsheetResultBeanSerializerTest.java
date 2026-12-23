package org.openl.rules.serialization.spr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.calc.SpreadsheetResultBean;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.serialization.ProjectJacksonObjectMapperFactoryBean;
import org.openl.rules.vm.SimpleRulesVM;

/**
 * The bean of a spreadsheet result is written as the bean serializer of Jackson writes it.
 *
 * @author Yury Molchan
 */
class SpreadsheetResultBeanSerializerTest {

    private static final int OTHER_TABLES = 40;

    private static XlsModuleOpenClass module;
    private static ClassLoader classLoader;
    /** The bean of a policy: a result of a certain table that holds results of no certain table. */
    private static Object policy;

    @BeforeAll
    static void compile(@TempDir Path project) throws Exception {
        write(project, "coverage", "SpreadsheetResult coverage(Double base, Integer number)", """
            | Name   | `= "cover" + number` |
            | Limit  | `= base * number`    |
            | Absent | `= (String) null`    |
            """);
        write(project, "coverages", "SpreadsheetResult[] coverages(Double base)", """
            | All | `= new SpreadsheetResult[] { coverage(base, 1), coverage(base, 2) }` |
            """);
        write(project, "policy", "SpreadsheetResult policy(Double base)", """
            | Number    | `= "P-1"`            |
            | Coverages | `= coverages(base)`  |
            | Main      | `= coverage(base, 3)` |
            """);
        for (var i = 0; i < OTHER_TABLES; i++) {
            write(project, "other" + i, "SpreadsheetResult other%d(Double base)".formatted(i), """
                | First%1$d  | `= base`     |
                | Second%1$d | `= base + 1` |
                """.formatted(i));
        }
        var compiled = new RulesEngineFactory<>(project.toString()).getCompiledOpenClass();
        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());
        module = (XlsModuleOpenClass) compiled.getOpenClass();
        classLoader = compiled.getClassLoader();
        var method = module.getMethods().stream().filter(m -> m.getName().equals("policy")).findFirst().orElseThrow();
        var env = new SimpleRulesVM().getRuntimeEnv();
        var result = method.invoke(module.newInstance(env), new Object[]{100.0}, env);
        policy = SpreadsheetResult.convertSpreadsheetResult(result, null);
    }

    private static void write(Path project, String file, String header, String steps) throws IOException {
        Files.writeString(project.resolve(file + ".md"), """
            ---
            table: Spreadsheet %s
            ---

            | Step | Formula |
            |------|---------|
            %s""".formatted(header, steps));
    }

    private static ObjectMapper mapper(JsonInclude.Include inclusion, boolean withSerializer) {
        var mapper = JsonMapper.builder().defaultPropertyInclusion(JsonInclude.Value.construct(inclusion, inclusion));
        if (withSerializer) {
            mapper.addModule(new SimpleModule().setSerializerModifier(SpreadsheetResultBeanSerializer.modifier()));
        }
        return mapper.build();
    }

    @Test
    void writesWhatJacksonWritesWhenEmptyPropertiesAreLeftOut() throws Exception {
        var expected = mapper(JsonInclude.Include.NON_NULL, false).writeValueAsString(policy);

        var json = mapper(JsonInclude.Include.NON_NULL, true).writeValueAsString(policy);

        assertEquals(expected, json);
        assertTrue(json.contains("\"name\":\"cover2\""), json);
        assertFalse(json.contains("null"), json);
    }

    @Test
    void writesWhatJacksonWritesWhenEmptyPropertiesAreWritten() throws Exception {
        var expected = mapper(JsonInclude.Include.ALWAYS, false).writeValueAsString(policy);

        var json = mapper(JsonInclude.Include.ALWAYS, true).writeValueAsString(policy);

        assertEquals(expected, json);
        assertTrue(json.contains("\"first0\":null"), json);
    }

    @Test
    void writesWhatJacksonWritesForAView() throws Exception {
        var expected = mapper(JsonInclude.Include.NON_NULL, false).writerWithView(Object.class)
                .writeValueAsString(policy);

        var json = mapper(JsonInclude.Include.NON_NULL, true).writerWithView(Object.class).writeValueAsString(policy);

        assertEquals(expected, json);
    }

    @Test
    void theObjectMapperOfAProjectWritesTheValuesOfABean() throws Exception {
        var factory = new ProjectJacksonObjectMapperFactoryBean();
        factory.setXlsModuleOpenClass(module);
        factory.setClassLoader(classLoader);
        var mapper = factory.createJacksonObjectMapper();

        assertEquals("""
            {"Number":"P-1","Coverages":[{"Name":"cover1","Limit":100.0},{"Name":"cover2","Limit":200.0}],\
            "Main":{"Name":"cover3","Limit":300.0}}""", mapper.writeValueAsString(policy));
        assertInstanceOf(SpreadsheetResultBeanSerializer.class,
                mapper.getSerializerProviderInstance().findValueSerializer(policy.getClass()));
    }

    @Test
    void tellsTheCellsABeanHasValuesFor() throws Exception {
        var coverages = (Object[]) policy.getClass().getMethod("getCoverages").invoke(policy);

        var filled = ((SpreadsheetResultBean) coverages[0]).filledCells();

        assertEquals(2, filled.size());
        assertTrue(filled.contains("$Name") || filled.contains("$Formula$Name"), filled::toString);
        assertThrows(UnsupportedOperationException.class, () -> filled.add("$Other"));
    }
}
