package org.openl.rules.maven.migration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Rules migration: replaces the names of the value types that OpenL Tablets 7.2.0 no longer reads, such as
 * {@code DoubleValue} and {@code org.openl.meta.IntValue}, with the Java types they stand for, as the migration notes
 * of 7.2.0 describe.
 * <p>
 * The names are replaced in table headers, in the types of the fields, the steps and the parameters, and in the code
 * of the cells, an array type included: {@code DoubleValue[]} becomes {@code Double[]}. {@code DoubleValuePercent}
 * becomes {@code Double}, as it already meant.
 * <p>
 * Only the code the compiler rejects is changed. A project that declares a type of such a name, as a Datatype named
 * {@code IntValue}, keeps it, and a text that only holds such a name, as a value of a Data table, stays as it is.
 * <p>
 * Migrator id: {@code rules.value-types}.
 *
 * @author Yury Molchan
 */
public final class RulesValueTypesMigrator extends AbstractMigrator {

    private static final String META = "org.openl.meta.";
    private static final List<CodeFix> FIXES = List.of(CodeFix.type(types(Map.ofEntries(
            Map.entry("BigDecimalValue", "BigDecimal"),
            Map.entry("BigIntegerValue", "BigInteger"),
            Map.entry("ByteValue", "Byte"),
            Map.entry("DoubleValue", "Double"),
            Map.entry("DoubleValuePercent", "Double"),
            Map.entry("FloatValue", "Float"),
            Map.entry("IntValue", "Integer"),
            Map.entry("LongValue", "Long"),
            Map.entry("ObjectValue", "Object"),
            Map.entry("ShortValue", "Short"),
            Map.entry("StringValue", "String")))));

    public RulesValueTypesMigrator() {
        super("rules.value-types",
                "replace the value types removed in OpenL 7.2.0",
                """
                Compiles the project and replaces the value types that are no longer found, such as DoubleValue,
                IntValue or org.openl.meta.BigDecimalValue, with the Java types they stand for: Double, Integer,
                BigDecimal. DoubleValuePercent becomes Double. Only the code that fails to compile on such a name
                changes, so a Datatype of the project named IntValue stays, as does a text of a Data table.
                """);
    }

    @Override
    public List<Path> migrate(Path sourceFolder, MigrationContext context) throws IOException {
        return RulesCodeIO.rewrite(this, sourceFolder, context, FIXES);
    }

    /**
     * The Java types by the short and the qualified names of the value types.
     */
    private static Map<String, String> types(Map<String, String> byShortName) {
        var types = new HashMap<String, String>();
        byShortName.forEach((name, type) -> {
            types.put(name, type);
            types.put(META + name, type);
        });
        return Map.copyOf(types);
    }
}
