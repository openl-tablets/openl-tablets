package org.openl.rules.table.properties.def;

import org.openl.message.Severity;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.table.constraints.Constraints;
import org.openl.rules.table.properties.def.TablePropertyDefinition.SystemValuePolicy;
import org.openl.rules.table.properties.inherit.InheritanceLevel;

/**
 * The definitions of the properties OpenL reads for itself: how a table is compiled, run, named and recorded.
 *
 * <p>They are written here by hand. The business properties are no part of them: those are declared by the files
 * of the business properties, and {@link DefaultPropertyDefinitions} gives both together.
 *
 * @author snshor Created Jul 21, 2009
 */
public final class OpenLPropertyDefinitions {
    private static final String FILTER_BY_USER_ROLE = "yes (coma separated filter specification by user role: category/role pairs)";
    private static final String DATE_TIME_FORMAT = "MM/dd/yyyy hh:mm a";
    private static final String VERSION = "Version";
    private static final String FALSE_VALUE = "false";

    private static final TablePropertyDefinition[] definitions;

    private OpenLPropertyDefinitions() {
    }

    static {
        definitions = new TablePropertyDefinition[26];

        definitions[0] = new TablePropertyDefinition();
        definitions[0].setConstraints(new Constraints("unique in:module"));
        definitions[0].setDeprecation("removed");
        definitions[0].setDescription("Deprecated. The name of the table displayed in OpenL Tablets");
        definitions[0].setDimensional(false);
        definitions[0].setDisplayName("Name");
        definitions[0].setErrorSeverity(Severity.WARN);
        definitions[0].setGroup("Info");
        definitions[0].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[0].setName("name");
        definitions[0].setPrimaryKey(false);
        definitions[0].setSecurityFilter("no");
        definitions[0].setSystem(false);
        definitions[0].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[1] = new TablePropertyDefinition();
        definitions[1].setConstraints(new Constraints("no"));
        definitions[1].setDescription("The category of the table. For a two-level category use the <category>-<subcategory> format.");
        definitions[1].setDimensional(false);
        definitions[1].setDisplayName("Category");
        definitions[1].setGroup("Info");
        definitions[1].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[1].setName("category");
        definitions[1].setPrimaryKey(false);
        definitions[1].setSecurityFilter(FILTER_BY_USER_ROLE);
        definitions[1].setSystem(false);
        definitions[1].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[2] = new TablePropertyDefinition();
        definitions[2].setConstraints(new Constraints("no"));
        definitions[2].setDescription("A name of a user created the table in OpenL Studio");
        definitions[2].setDimensional(false);
        definitions[2].setDisplayName("Created By");
        definitions[2].setGroup("Info");
        definitions[2].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[2].setName("createdBy");
        definitions[2].setPrimaryKey(false);
        definitions[2].setSecurityFilter("no");
        definitions[2].setSystem(true);
        definitions[2].setSystemValueDescriptor("currentUser");
        definitions[2].setSystemValuePolicy(SystemValuePolicy.IF_BLANK_ONLY);
        definitions[2].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[3] = new TablePropertyDefinition();
        definitions[3].setConstraints(new Constraints("no"));
        definitions[3].setDescription("Date of the table creation in OpenL Studio");
        definitions[3].setDimensional(false);
        definitions[3].setDisplayName("Created On");
        definitions[3].setFormat(DATE_TIME_FORMAT);
        definitions[3].setGroup("Info");
        definitions[3].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[3].setName("createdOn");
        definitions[3].setPrimaryKey(false);
        definitions[3].setSecurityFilter("no");
        definitions[3].setSystem(true);
        definitions[3].setSystemValueDescriptor("currentDate");
        definitions[3].setSystemValuePolicy(SystemValuePolicy.IF_BLANK_ONLY);
        definitions[3].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.util.Date.class));

        definitions[4] = new TablePropertyDefinition();
        definitions[4].setConstraints(new Constraints("no"));
        definitions[4].setDescription("A name of a user last modified the table in OpenL Studio");
        definitions[4].setDimensional(false);
        definitions[4].setDisplayName("Modified By");
        definitions[4].setGroup("Info");
        definitions[4].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[4].setName("modifiedBy");
        definitions[4].setPrimaryKey(false);
        definitions[4].setSecurityFilter("no");
        definitions[4].setSystem(true);
        definitions[4].setSystemValueDescriptor("currentUser");
        definitions[4].setSystemValuePolicy(SystemValuePolicy.ON_EACH_EDIT);
        definitions[4].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[5] = new TablePropertyDefinition();
        definitions[5].setConstraints(new Constraints("no"));
        definitions[5].setDescription("The date of the last table modification in OpenL Studio");
        definitions[5].setDimensional(false);
        definitions[5].setDisplayName("Modified On");
        definitions[5].setFormat(DATE_TIME_FORMAT);
        definitions[5].setGroup("Info");
        definitions[5].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[5].setName("modifiedOn");
        definitions[5].setPrimaryKey(false);
        definitions[5].setSecurityFilter("no");
        definitions[5].setSystem(true);
        definitions[5].setSystemValueDescriptor("currentDate");
        definitions[5].setSystemValuePolicy(SystemValuePolicy.ON_EACH_EDIT);
        definitions[5].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.util.Date.class));

        definitions[6] = new TablePropertyDefinition();
        definitions[6].setConstraints(new Constraints("no"));
        definitions[6].setDescription("Any additional information to clarify the use of the table");
        definitions[6].setDimensional(false);
        definitions[6].setDisplayName("Description");
        definitions[6].setGroup("Info");
        definitions[6].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[6].setName("description");
        definitions[6].setPrimaryKey(false);
        definitions[6].setSecurityFilter("no");
        definitions[6].setSystem(false);
        definitions[6].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[7] = new TablePropertyDefinition();
        definitions[7].setConstraints(new Constraints("no"));
        definitions[7].setDescription("Comma separated tags to be used for search, navigation, etc");
        definitions[7].setDimensional(false);
        definitions[7].setDisplayName("Tags");
        definitions[7].setGroup("Info");
        definitions[7].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[7].setName("tags");
        definitions[7].setPrimaryKey(false);
        definitions[7].setSecurityFilter("no");
        definitions[7].setSystem(false);
        definitions[7].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String[].class));

        definitions[8] = new TablePropertyDefinition();
        definitions[8].setConstraints(new Constraints("regexp:([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})"));
        definitions[8].setDescription("Defines a version of this table. The “version” should be different for each table with the same signature and business dimensional properties values");
        definitions[8].setDimensional(false);
        definitions[8].setDisplayName(VERSION);
        definitions[8].setErrorSeverity(Severity.WARN);
        definitions[8].setGroup(VERSION);
        definitions[8].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[8].setName("version");
        definitions[8].setPrimaryKey(false);
        definitions[8].setSystem(false);
        definitions[8].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_TBASIC, XlsNodeTypes.XLS_COLUMN_MATCH, XlsNodeTypes.XLS_METHOD});
        definitions[8].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[9] = new TablePropertyDefinition();
        definitions[9].setConstraints(new Constraints("unique in:TableGroup"));
        definitions[9].setDefaultValue("true");
        definitions[9].setDescription("Indicates if the current table version is active or not");
        definitions[9].setDimensional(false);
        definitions[9].setDisplayName("Active");
        definitions[9].setGroup(VERSION);
        definitions[9].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[9].setName("active");
        definitions[9].setPrimaryKey(false);
        definitions[9].setSystem(false);
        definitions[9].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_TBASIC, XlsNodeTypes.XLS_COLUMN_MATCH, XlsNodeTypes.XLS_METHOD});
        definitions[9].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.Boolean.class));

        definitions[10] = new TablePropertyDefinition();
        definitions[10].setConstraints(new Constraints("unique in:module&regexp:([a-zA-Z_][a-zA-Z0-9_]*)"));
        definitions[10].setDescription("Unique ID to be used for calling the rule table");
        definitions[10].setDimensional(false);
        definitions[10].setDisplayName("ID");
        definitions[10].setErrorSeverity(Severity.ERROR);
        definitions[10].setGroup("Dev");
        definitions[10].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.TABLE});
        definitions[10].setName("id");
        definitions[10].setPrimaryKey(false);
        definitions[10].setSecurityFilter("no");
        definitions[10].setSystem(false);
        definitions[10].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_TBASIC, XlsNodeTypes.XLS_COLUMN_MATCH, XlsNodeTypes.XLS_METHOD});
        definitions[10].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[11] = new TablePropertyDefinition();
        definitions[11].setConstraints(new Constraints("one of: common, vocabulary[N], main[N]"));
        definitions[11].setDescription("The property to be used for managing dependencies between build phases");
        definitions[11].setDimensional(false);
        definitions[11].setDisplayName("Build Phase");
        definitions[11].setGroup("Dev");
        definitions[11].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[11].setName("buildPhase");
        definitions[11].setPrimaryKey(false);
        definitions[11].setSecurityFilter("no");
        definitions[11].setSystem(false);
        definitions[11].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[12] = new TablePropertyDefinition();
        definitions[12].setDescription("On/Off validation mode for the rule table");
        definitions[12].setDimensional(false);
        definitions[12].setDisplayName("Validate DT");
        definitions[12].setGroup("Dev");
        definitions[12].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[12].setName("validateDT");
        definitions[12].setPrimaryKey(false);
        definitions[12].setSecurityFilter("no");
        definitions[12].setSystem(false);
        definitions[12].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_PROPERTIES});
        definitions[12].setType(org.openl.types.java.JavaOpenClass.getOpenClass(org.openl.rules.enumeration.ValidateDTEnum.class));

        definitions[13] = new TablePropertyDefinition();
        definitions[13].setDefaultValue(FALSE_VALUE);
        definitions[13].setDescription("Defines whether to raise an error in case no rules are matched");
        definitions[13].setDimensional(false);
        definitions[13].setDisplayName("Fail On Miss");
        definitions[13].setGroup("Dev");
        definitions[13].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[13].setName("failOnMiss");
        definitions[13].setPrimaryKey(false);
        definitions[13].setSystem(false);
        definitions[13].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_PROPERTIES});
        definitions[13].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.Boolean.class));

        definitions[14] = new TablePropertyDefinition();
        definitions[14].setConstraints(new Constraints("Worksheet, Workbook, Module"));
        definitions[14].setDescription("The scope for a properties table");
        definitions[14].setDimensional(false);
        definitions[14].setDisplayName("Scope");
        definitions[14].setGroup("Dev");
        definitions[14].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.GLOBAL, InheritanceLevel.MODULE, InheritanceLevel.CATEGORY});
        definitions[14].setName("scope");
        definitions[14].setPrimaryKey(false);
        definitions[14].setSystem(false);
        definitions[14].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_PROPERTIES});
        definitions[14].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[15] = new TablePropertyDefinition();
        definitions[15].setConstraints(new Constraints("Worksheet, Workbook, Module"));
        definitions[15].setDefaultValue("0");
        definitions[15].setDescription("The priority for for global properties");
        definitions[15].setDimensional(false);
        definitions[15].setDisplayName("Priority");
        definitions[15].setGroup("Dev");
        definitions[15].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.GLOBAL});
        definitions[15].setName("priority");
        definitions[15].setPrimaryKey(false);
        definitions[15].setSystem(false);
        definitions[15].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_PROPERTIES});
        definitions[15].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.Integer.class));

        definitions[16] = new TablePropertyDefinition();
        definitions[16].setConstraints(new Constraints("regexp:([a-zA-Z_]{1}[a-zA-Z0-9_]*(\\.[a-zA-Z_]{1}[a-zA-Z0-9_]*)*)"));
        definitions[16].setDefaultValue("org.openl.generated.beans");
        definitions[16].setDescription("The name of the package for datatype generation");
        definitions[16].setDimensional(false);
        definitions[16].setDisplayName("Datatype Package");
        definitions[16].setGroup("Dev");
        definitions[16].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.TABLE});
        definitions[16].setName("datatypePackage");
        definitions[16].setPrimaryKey(false);
        definitions[16].setSystem(false);
        definitions[16].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DATATYPE, XlsNodeTypes.XLS_PROPERTIES});
        definitions[16].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[17] = new TablePropertyDefinition();
        definitions[17].setConstraints(new Constraints("regexp:([a-zA-Z_]{1}[a-zA-Z0-9_]*(\\.[a-zA-Z_]{1}[a-zA-Z0-9_]*)*)"));
        definitions[17].setDefaultValue("org.openl.generated.spreadsheetresults");
        definitions[17].setDescription("The name of the package for spreadsheet result beans generation");
        definitions[17].setDimensional(false);
        definitions[17].setDisplayName("Spreadsheet Result Package");
        definitions[17].setGroup("Dev");
        definitions[17].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.GLOBAL});
        definitions[17].setName("spreadsheetResultPackage");
        definitions[17].setPrimaryKey(false);
        definitions[17].setSystem(false);
        definitions[17].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_PROPERTIES});
        definitions[17].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[18] = new TablePropertyDefinition();
        definitions[18].setDescription("Defines whether or not to use cache while recalculating the table for a variation, depending on the rule input");
        definitions[18].setDimensional(false);
        definitions[18].setDisplayName("Cacheable");
        definitions[18].setGroup("Dev");
        definitions[18].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[18].setName("cacheable");
        definitions[18].setPrimaryKey(false);
        definitions[18].setSystem(false);
        definitions[18].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_TBASIC, XlsNodeTypes.XLS_COLUMN_MATCH, XlsNodeTypes.XLS_METHOD, XlsNodeTypes.XLS_PROPERTIES});
        definitions[18].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.Boolean.class));

        definitions[19] = new TablePropertyDefinition();
        definitions[19].setDescription("The way of recalculation of the table for a variation - slightly varied input parameter(s)");
        definitions[19].setDimensional(false);
        definitions[19].setDisplayName("Recalculate");
        definitions[19].setGroup("Dev");
        definitions[19].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[19].setName("recalculate");
        definitions[19].setPrimaryKey(false);
        definitions[19].setSystem(false);
        definitions[19].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_TBASIC, XlsNodeTypes.XLS_COLUMN_MATCH, XlsNodeTypes.XLS_METHOD, XlsNodeTypes.XLS_PROPERTIES});
        definitions[19].setType(org.openl.types.java.JavaOpenClass.getOpenClass(org.openl.rules.enumeration.RecalculateEnum.class));

        definitions[20] = new TablePropertyDefinition();
        definitions[20].setDefaultValue("SKIP");
        definitions[20].setDescription("The way of processing result calculation of the DT table");
        definitions[20].setDimensional(false);
        definitions[20].setDisplayName("Empty Result Processing");
        definitions[20].setGroup("Dev");
        definitions[20].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[20].setName("emptyResultProcessing");
        definitions[20].setPrimaryKey(false);
        definitions[20].setSystem(false);
        definitions[20].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_PROPERTIES});
        definitions[20].setType(org.openl.types.java.JavaOpenClass.getOpenClass(org.openl.rules.enumeration.DTEmptyResultProcessingEnum.class));

        definitions[21] = new TablePropertyDefinition();
        definitions[21].setConstraints(new Constraints("regexp:(-?[0-9][0-9]?|([1-9][0-9]?)?sf)"));
        definitions[21].setDescription("Precision of comparing the returned results with the expected ones");
        definitions[21].setDimensional(false);
        definitions[21].setDisplayName("Precision");
        definitions[21].setGroup("Dev");
        definitions[21].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[21].setName("precision");
        definitions[21].setPrimaryKey(false);
        definitions[21].setSystem(false);
        definitions[21].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_TEST_METHOD, XlsNodeTypes.XLS_PROPERTIES});
        definitions[21].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.String.class));

        definitions[22] = new TablePropertyDefinition();
        definitions[22].setDefaultValue(FALSE_VALUE);
        definitions[22].setDescription("Controls generation additional properties with table structure details in an output model");
        definitions[22].setDimensional(false);
        definitions[22].setDisplayName("Table Structure Details");
        definitions[22].setGroup("Dev");
        definitions[22].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[22].setName("tableStructureDetails");
        definitions[22].setPrimaryKey(false);
        definitions[22].setSecurityFilter("no");
        definitions[22].setSystem(false);
        definitions[22].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_PROPERTIES});
        definitions[22].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.Boolean.class));

        definitions[23] = new TablePropertyDefinition();
        definitions[23].setDefaultValue("true");
        definitions[23].setDescription("Controls new Spreadsheet Auto Type Discovery feature.");
        definitions[23].setDimensional(false);
        definitions[23].setDisplayName("Auto Type Discovery");
        definitions[23].setGroup("Dev");
        definitions[23].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[23].setName("autoType");
        definitions[23].setPrimaryKey(false);
        definitions[23].setSecurityFilter("no");
        definitions[23].setSystem(false);
        definitions[23].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_PROPERTIES});
        definitions[23].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.Boolean.class));

        definitions[24] = new TablePropertyDefinition();
        definitions[24].setDefaultValue("true");
        definitions[24].setDescription("If true calculates all cells in the Spreadsheet, otherwise calculates only cells these are requred for a result. By default = true.");
        definitions[24].setDimensional(false);
        definitions[24].setDisplayName("Calculate All Cells");
        definitions[24].setGroup("Dev");
        definitions[24].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[24].setName("calculateAllCells");
        definitions[24].setPrimaryKey(false);
        definitions[24].setSecurityFilter("no");
        definitions[24].setSystem(false);
        definitions[24].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_PROPERTIES});
        definitions[24].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.Boolean.class));

        definitions[25] = new TablePropertyDefinition();
        definitions[25].setDefaultValue(FALSE_VALUE);
        definitions[25].setDescription("Controls parallel execution feature. By default = false.");
        definitions[25].setDimensional(false);
        definitions[25].setDisplayName("Concurrent Execution");
        definitions[25].setGroup("Dev");
        definitions[25].setInheritanceLevel(new InheritanceLevel[]{InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE});
        definitions[25].setName("parallel");
        definitions[25].setPrimaryKey(false);
        definitions[25].setSecurityFilter("no");
        definitions[25].setSystem(false);
        definitions[25].setTableType(new XlsNodeTypes[]{XlsNodeTypes.XLS_DT, XlsNodeTypes.XLS_SPREADSHEET, XlsNodeTypes.XLS_TBASIC, XlsNodeTypes.XLS_COLUMN_MATCH, XlsNodeTypes.XLS_METHOD, XlsNodeTypes.XLS_PROPERTIES});
        definitions[25].setType(org.openl.types.java.JavaOpenClass.getOpenClass(java.lang.Boolean.class));
    }

    /** The definitions, in the order OpenL Studio lists them. */
    public static TablePropertyDefinition[] getDefinitions() {
        return definitions;
    }

}
