package org.openl.rules.table.properties.def;

import java.util.Date;
import java.util.stream.Stream;

import org.openl.message.Severity;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.table.constraints.Constraints;
import org.openl.rules.table.properties.def.TablePropertyDefinition.SystemValuePolicy;
import org.openl.rules.table.properties.inherit.InheritanceLevel;
import org.openl.types.java.JavaOpenClass;

/**
 * The definitions of the properties OpenL reads for itself: how a table is compiled, run, named and recorded.
 *
 * <p>They are written here by hand. The business properties are no part of them: those are declared by the files
 * of the business properties, and {@link DefaultPropertyDefinitions} gives both together.
 *
 * @author snshor Created Jul 21, 2009
 */
public final class OpenLPropertyDefinitions {
    static final String DATE_TIME_FORMAT = "MM/dd/yyyy hh:mm a";
    private static final String VERSION = "Version";
    private static final String FALSE_VALUE = "false";

    /** The words Java reserves: no part of the name of a package may be one of them. */
    private static final String RESERVED_WORDS = String.join("|",
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
            "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
            "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private",
            "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
            "throw", "throws", "transient", "try", "void", "volatile", "while", "_", "true", "false", "null");

    /** One part of the name of a package: Latin letters, digits and {@code _}, not starting with a digit. */
    private static final String PACKAGE_PART = "(?!(?:" + RESERVED_WORDS + ")\\b)[a-zA-Z_][a-zA-Z0-9_]*";

    /**
     * The constraint of a property naming the Java package of generated classes.
     *
     * <p>The name is parts separated by dots. A part is not a word Java reserves, such as {@code enum}, {@code class}
     * or {@code true}, even though the generated classes would load: Java code could not refer to them.
     */
    public static final String JAVA_PACKAGE = "regexp:" + PACKAGE_PART + "(?:\\." + PACKAGE_PART + ")*";

    private static final XlsNodeTypes[] METHODS = { XlsNodeTypes.XLS_DT,
            XlsNodeTypes.XLS_SPREADSHEET,
            XlsNodeTypes.XLS_TBASIC,
            XlsNodeTypes.XLS_COLUMN_MATCH,
            XlsNodeTypes.XLS_METHOD };

    private static final TablePropertyDefinition[] definitions = {
            new Definition("name", "Name", "Info", String.class,
                    "Deprecated. The name of the table displayed in OpenL Tablets")
                .levels(InheritanceLevel.TABLE)
                .constraints("unique in:module")
                .errorSeverity(Severity.WARN)
                .deprecation("removed")
                .build(),
            new Definition("category", "Category", "Info", String.class,
                    "The category of the table. For a two-level category use the <category>-<subcategory> format.")
                .levels(InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .constraints("no")
                .build(),
            new Definition("createdBy", "Created By", "Info", String.class,
                    "A name of a user created the table in OpenL Studio")
                .levels(InheritanceLevel.TABLE)
                .constraints("no")
                .system("currentUser", SystemValuePolicy.IF_BLANK_ONLY)
                .build(),
            new Definition("createdOn", "Created On", "Info", Date.class,
                    "Date of the table creation in OpenL Studio")
                .levels(InheritanceLevel.TABLE)
                .constraints("no")
                .format(DATE_TIME_FORMAT)
                .system("currentDate", SystemValuePolicy.IF_BLANK_ONLY)
                .build(),
            new Definition("modifiedBy", "Modified By", "Info", String.class,
                    "A name of a user last modified the table in OpenL Studio")
                .levels(InheritanceLevel.TABLE)
                .constraints("no")
                .system("currentUser", SystemValuePolicy.ON_EACH_EDIT)
                .build(),
            new Definition("modifiedOn", "Modified On", "Info", Date.class,
                    "The date of the last table modification in OpenL Studio")
                .levels(InheritanceLevel.TABLE)
                .constraints("no")
                .format(DATE_TIME_FORMAT)
                .system("currentDate", SystemValuePolicy.ON_EACH_EDIT)
                .build(),
            new Definition("description", "Description", "Info", String.class,
                    "Any additional information to clarify the use of the table")
                .levels(InheritanceLevel.TABLE)
                .constraints("no")
                .build(),
            new Definition("tags", "Tags", "Info", String[].class,
                    "Comma separated tags to be used for search, navigation, etc")
                .levels(InheritanceLevel.TABLE)
                .constraints("no")
                .build(),
            new Definition("version", VERSION, VERSION, String.class,
                    "Defines a version of this table. The “version” should be different for each table with the same signature and business dimensional properties values")
                .levels(InheritanceLevel.TABLE)
                .methods()
                .constraints("regexp:([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})")
                .errorSeverity(Severity.WARN)
                .build(),
            new Definition("active", "Active", VERSION, Boolean.class,
                    "Indicates if the current table version is active or not")
                .levels(InheritanceLevel.TABLE)
                .methods()
                .constraints("unique in:TableGroup")
                .defaultValue("true")
                .build(),
            new Definition("id", "ID", "Dev", String.class,
                    "Unique ID to be used for calling the rule table")
                .levels(InheritanceLevel.TABLE)
                .methods()
                .constraints("unique in:module&regexp:([a-zA-Z_][a-zA-Z0-9_]*)")
                .errorSeverity(Severity.ERROR)
                .build(),
            new Definition("buildPhase", "Build Phase", "Dev", String.class,
                    "The property to be used for managing dependencies between build phases")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .constraints("one of: common, vocabulary[N], main[N]")
                .build(),
            new Definition("validateDT", "Validate DT", "Dev", org.openl.rules.enumeration.ValidateDTEnum.class,
                    "On/Off validation mode for the rule table")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .tables(XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_PROPERTIES)
                .build(),
            new Definition("failOnMiss", "Fail On Miss", "Dev", Boolean.class,
                    "Defines whether to raise an error in case no rules are matched")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .tables(XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_PROPERTIES)
                .defaultValue(FALSE_VALUE)
                .build(),
            new Definition("scope", "Scope", "Dev", String.class,
                    "The scope for a properties table")
                .levels(InheritanceLevel.GLOBAL, InheritanceLevel.MODULE, InheritanceLevel.CATEGORY)
                .tables(XlsNodeTypes.XLS_PROPERTIES)
                .constraints("Worksheet, Workbook, Module")
                .build(),
            new Definition("priority", "Priority", "Dev", Integer.class,
                    "The priority for for global properties")
                .levels(InheritanceLevel.GLOBAL)
                .tables(XlsNodeTypes.XLS_PROPERTIES)
                .constraints("Worksheet, Workbook, Module")
                .defaultValue("0")
                .build(),
            new Definition("datatypePackage", "Datatype Package", "Dev", String.class,
                    "The name of the package for datatype generation")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.TABLE)
                .tables(XlsNodeTypes.XLS_DATATYPE, XlsNodeTypes.XLS_PROPERTIES)
                .constraints(JAVA_PACKAGE)
                .defaultValue("org.openl.generated.beans")
                .build(),
            new Definition("spreadsheetResultPackage", "Spreadsheet Result Package", "Dev", String.class,
                    "The name of the package for spreadsheet result beans generation")
                .levels(InheritanceLevel.GLOBAL)
                .tables(XlsNodeTypes.XLS_PROPERTIES)
                .constraints(JAVA_PACKAGE)
                .defaultValue("org.openl.generated.spreadsheetresults")
                .build(),
            new Definition("cacheable", "Cacheable", "Dev", Boolean.class,
                    "Defines whether or not to use cache while recalculating the table for a variation, depending on the rule input")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .methods(XlsNodeTypes.XLS_PROPERTIES)
                .build(),
            new Definition("recalculate", "Recalculate", "Dev", org.openl.rules.enumeration.RecalculateEnum.class,
                    "The way of recalculation of the table for a variation - slightly varied input parameter(s)")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .methods(XlsNodeTypes.XLS_PROPERTIES)
                .build(),
            new Definition("emptyResultProcessing", "Empty Result Processing", "Dev", org.openl.rules.enumeration.DTEmptyResultProcessingEnum.class,
                    "The way of processing result calculation of the DT table")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .tables(XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_PROPERTIES)
                .defaultValue("SKIP")
                .build(),
            new Definition("precision", "Precision", "Dev", String.class,
                    "Precision of comparing the returned results with the expected ones")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .tables(XlsNodeTypes.XLS_TEST_METHOD, XlsNodeTypes.XLS_PROPERTIES)
                .constraints("regexp:(-?[0-9][0-9]?|([1-9][0-9]?)?sf)")
                .build(),
            new Definition("tableStructureDetails", "Table Structure Details", "Dev", Boolean.class,
                    "Controls generation additional properties with table structure details in an output model")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .tables(XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_PROPERTIES)
                .defaultValue(FALSE_VALUE)
                .build(),
            new Definition("autoType", "Auto Type Discovery", "Dev", Boolean.class,
                    "Controls new Spreadsheet Auto Type Discovery feature.")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .tables(XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_PROPERTIES)
                .defaultValue("true")
                .build(),
            new Definition("calculateAllCells", "Calculate All Cells", "Dev", Boolean.class,
                    "If true calculates all cells in the Spreadsheet, otherwise calculates only cells these are requred for a result. By default = true.")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .tables(XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_PROPERTIES)
                .defaultValue("true")
                .build(),
            new Definition("parallel", "Concurrent Execution", "Dev", Boolean.class,
                    "Controls parallel execution feature. By default = false.")
                .levels(InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE)
                .methods(XlsNodeTypes.XLS_PROPERTIES)
                .defaultValue(FALSE_VALUE)
                .build() };

    private OpenLPropertyDefinitions() {
    }

    /** The definitions, in the order OpenL Studio lists them. */
    public static TablePropertyDefinition[] getDefinitions() {
        return definitions;
    }

    /** Writes one definition: what every property has first, then what only some have. */
    private static final class Definition {

        private final TablePropertyDefinition built = new TablePropertyDefinition();

        Definition(String name, String displayName, String group, Class<?> type, String description) {
            built.setName(name);
            built.setDisplayName(displayName);
            built.setGroup(group);
            built.setType(JavaOpenClass.getOpenClass(type));
            built.setDescription(description);
        }

        /** Where the property may be set. */
        Definition levels(InheritanceLevel... levels) {
            built.setInheritanceLevel(levels);
            return this;
        }

        /** The kinds of tables that take the property. */
        Definition tables(XlsNodeTypes... types) {
            built.setTableType(types);
            return this;
        }

        /** The property is taken by the tables a rule calls as a method, and by the given kinds of tables. */
        Definition methods(XlsNodeTypes... more) {
            return tables(Stream.concat(Stream.of(METHODS), Stream.of(more)).toArray(XlsNodeTypes[]::new));
        }

        Definition constraints(String constraints) {
            built.setConstraints(new Constraints(constraints));
            return this;
        }

        Definition defaultValue(String value) {
            built.setDefaultValue(value);
            return this;
        }

        Definition format(String format) {
            built.setFormat(format);
            return this;
        }

        /** OpenL Studio fills the property itself. */
        Definition system(String descriptor, SystemValuePolicy policy) {
            built.setSystem(true);
            built.setSystemValueDescriptor(descriptor);
            built.setSystemValuePolicy(policy);
            return this;
        }

        Definition errorSeverity(Severity severity) {
            built.setErrorSeverity(severity);
            return this;
        }

        Definition deprecation(String deprecation) {
            built.setDeprecation(deprecation);
            return this;
        }

        TablePropertyDefinition build() {
            return built;
        }
    }
}
