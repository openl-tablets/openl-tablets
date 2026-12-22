package org.openl.rules.binding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.binding.impl.DataKeyUsage;
import org.openl.binding.impl.NodeType;
import org.openl.binding.impl.NodeUsage;
import org.openl.binding.impl.StringLiteralUsage;
import org.openl.domain.EnumDomain;
import org.openl.rules.BaseOpenlBuilderHelper;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.CellMetaInfo;

class NodeUsagesMetaInfoTest extends BaseOpenlBuilderHelper {
    private static final String SRC = "test/rules/binding/NodeUsagesMetaInfoTest.xls";
    private TableSyntaxNode dataA;
    private TableSyntaxNode dataB;
    private TableSyntaxNode dataC;
    private TableSyntaxNode carType;
    private TableSyntaxNode typeB;
    private TableSyntaxNode typeC;
    private TableSyntaxNode typeCTransposed;
    private TableSyntaxNode rule1;
    private TableSyntaxNode rule2;
    private TableSyntaxNode rule3;
    private TableSyntaxNode rule4;
    private TableSyntaxNode convert;
    private TableSyntaxNode method1;
    private TableSyntaxNode method3;
    private TableSyntaxNode method4;
    private TableSyntaxNode methodFoo;
    private TableSyntaxNode assetsCompare;
    private TableSyntaxNode totalAssets;
    private TableSyntaxNode miscAssets;
    private TableSyntaxNode constructors;
    private TableSyntaxNode arrayNodeHints;
    private TableSyntaxNode ternaryOpHints;
    private TableSyntaxNode tab;
    private TableSyntaxNode tabs;
    private TableSyntaxNode tabs1;
    private TableSyntaxNode tabs1t;
    private TableSyntaxNode tabs2;
    private TableSyntaxNode tabs2t;
    private TableSyntaxNode tabs4;
    private TableSyntaxNode tabs4t;
    private TableSyntaxNode myDatatype;
    private TableSyntaxNode myDatatypeRule;
    private TableSyntaxNode main;
    private TableSyntaxNode mySpr1;
    private TableSyntaxNode alias1;
    private TableSyntaxNode alias2;
    private TableSyntaxNode myRule;
    private TableSyntaxNode checkApplications;
    private TableSyntaxNode myDatatype1;
    private TableSyntaxNode constant1;
    private TableSyntaxNode sprSimpleRetType1;
    private TableSyntaxNode sprSimpleRetType2;
    private TableSyntaxNode sprSimpleRetType3;

    public NodeUsagesMetaInfoTest() {
        super(SRC);
    }

    @BeforeEach
    void setUp() {
        dataA = findTable("Data String dataA");
        dataB = findTable("Data TypeB dataB");
        dataC = findTable("Data TypeC dataC");
        carType = findTable("Datatype CarType <String>");
        typeB = findTable("Datatype TypeB");
        typeC = findTable("Datatype TypeC extends TypeB");
        typeCTransposed = findTable("Datatype TypeCTransposed extends TypeB");
        rule1 = findTable("Rules TypeB rule1(TypeB typeB, TypeC typeC)");
        rule2 = findTable("Rules TypeB rule2(TypeB typeB, TypeC typeC)");
        rule3 = findTable("Rules TypeB rule3(TypeB typeB, TypeC typeC)");
        rule4 = findTable("Rules TypeB rule4(TypeB typeB, TypeC typeC)");
        convert = findTable("Method TypeB[][] convert(TypeC[][] param)");
        method1 = findTable("Method String method1(TypeC[][] param)");
        method3 = findTable("Method String method3(TypeC[][] param)");
        method4 = findTable("Method String method4(TypeC[][] param)");
        methodFoo = findTable("Method Object Foo (Object object)");

        assetsCompare = findTable("Spreadsheet SpreadsheetResult AssetsCompare ()");
        totalAssets = findTable("Spreadsheet SpreadsheetResult TotalAssets ()");
        miscAssets = findTable(
                "Spreadsheet SpreadsheetResult MiscAssets (SpreadsheetResultTotalAssets totalAssets1, SpreadsheetResult totalAssets2)");
        constructors = findTable("Spreadsheet SpreadsheetResult constructorHints()");
        arrayNodeHints = findTable("Spreadsheet SpreadsheetResult arrayNodeHints()");
        ternaryOpHints = findTable("Spreadsheet SpreadsheetResult ternaryOp (String spreadsheetResult)");
        tab = findTable("SmartRules String Tab(String componentID)");
        tabs = findTable("SmartRules Tabs Tabs(String componentID)");
        tabs1 = findTable("SmartRules Tabs Tabs1(String componentID)");
        tabs1t = findTable("SmartRules Tabs Tabs1t(String componentID)");
        tabs2 = findTable("SmartRules Tabs Tabs2(String componentID)");
        tabs2t = findTable("SmartRules Tabs Tabs2t(String componentID)");
        tabs4 = findTable("SmartRules Tabs Tabs4(String componentID)");
        tabs4t = findTable("SmartRules Tabs Tabs4t(String componentID)");
        myDatatype = findTable("Datatype MyDatatype");
        myDatatypeRule = findTable("SmartRules MyDatatype[] myDatatypeRule(int a)");
        main = findTable("Spreadsheet SpreadsheetResult main ()");
        mySpr1 = findTable("Spreadsheet String mySpr1(String x)");
        myRule = findTable("Rules Double myRule(String param1, String param2)");
        alias1 = findTable("Datatype Alias1 <String>");
        alias2 = findTable("Datatype Alias2 <String>");
        checkApplications = findTable("SmartRules String[] CheckApplications (String param)");
        myDatatype1 = findTable("Datatype MyDatatype1");
        constant1 = findTable("Constants ValidationErrors");
        sprSimpleRetType1 = findTable("Spreadsheet DoubleRange SprSimpleRetType1()");
        sprSimpleRetType2 = findTable("Spreadsheet Double SprSimpleRetType2()");
        sprSimpleRetType3 = findTable("Spreadsheet Date SprSimpleRetType3()");
    }

    @Test
    void testDataTableReference() {
        // Reference in dataB table points to dataA
        var nodeUsages = assertMetaInfo(dataB, 0, 2, 1);

        assertNodeUsage(dataA.getUri(), nodeUsages.getFirst(), "Data String dataA", 1, 6, NodeType.DATA);

        // Reference in empty dataC table points to dataA
        nodeUsages = assertMetaInfo(dataC, 0, 2, 1);

        assertNodeUsage(dataA.getUri(), nodeUsages.getFirst(), "Data String dataA", 1, 6, NodeType.DATA);

        // Reference in empty dataC table points to dataB
        nodeUsages = assertMetaInfo(dataC, 1, 2, 1);

        assertNodeUsage(dataB.getUri(), nodeUsages.getFirst(), "Data TypeB dataB", 1, 6, NodeType.DATA);
    }

    @Test
    void testDataTableKeyLeadsToItsRecord() {
        // The key a1 in dataB leads to the cell of dataA that holds it
        var cell = dataB.getGridTable().getCell(0, 4);
        var metaInfo = dataB.getMetaInfoReader().getMetaInfo(cell.getAbsoluteRow(), cell.getAbsoluteColumn());

        assertNotNull(metaInfo);
        assertEquals(1, metaInfo.getUsedNodes().size());
        var keyUsage = metaInfo.getUsedNodes().getFirst();
        assertNodeUsage(dataA.getUri(), keyUsage, "Data String dataA", 0, 2, NodeType.DATA);
        assertEquals("B20", assertInstanceOf(DataKeyUsage.class, keyUsage).getCell());
        // The cell still offers the keys of dataA to choose from: it holds a plain value, not an expression
        assertInstanceOf(EnumDomain.class, metaInfo.getDataType().getDomain());
        assertFalse(CellMetaInfo.isCellContainsNodeUsages(metaInfo));
    }

    @Test
    void testDataTypeNodeInDataTable() {
        var nodeUsages = assertMetaInfo(dataB, 0, 0, 1);

        assertNodeUsage(typeB.getUri(), nodeUsages.getFirst(), "Datatype TypeB", 5, 10, NodeType.DATATYPE);
    }

    @Test
    void testDataTypeTable() {
        var nodeUsages = assertMetaInfo(typeC, 0, 0, 1);

        assertNodeUsage(typeB.getUri(), nodeUsages.getFirst(), "Datatype TypeB", 23, 28, NodeType.DATATYPE);

        nodeUsages = assertMetaInfo(typeC, 0, 1, 1);

        assertNodeUsage(typeB.getUri(), nodeUsages.getFirst(), "Datatype TypeB", 0, 5, NodeType.DATATYPE);

        nodeUsages = assertMetaInfo(typeC, 0, 2, 1);

        assertNodeUsage(typeB.getUri(), nodeUsages.getFirst(), "Datatype TypeB", 0, 5, NodeType.DATATYPE);

        nodeUsages = assertMetaInfo(typeC, 0, 3, 1);

        assertNodeUsage(carType.getUri(), nodeUsages.getFirst(), "Datatype CarType <String>", 0, 7, NodeType.DATATYPE);
    }

    @Test
    void testLinksInDecisionTableHeader() {
        var usedNodes = assertMetaInfo(rule1, 0, 0, 3);

        assertNodeUsage(typeB.getUri(), usedNodes.getFirst(), "Datatype TypeB", 6, 11, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB", 18, 23, NodeType.DATATYPE);

        assertNodeUsage(typeC.getUri(), usedNodes.get(2), "Datatype TypeC extends TypeB", 31, 36, NodeType.DATATYPE);

        usedNodes = assertMetaInfo(rule1, 1, 3, 1);

        assertNodeUsage(carType.getUri(), usedNodes.getFirst(), "Datatype CarType <String>", 0, 7, NodeType.DATATYPE);

        usedNodes = assertMetaInfo(rule1, 2, 3, 1);

        assertNodeUsage(typeB.getUri(), usedNodes.getFirst(), "Datatype TypeB", 0, 5, NodeType.DATATYPE);

        assertCellType(rule1, 1, 5, "CarType");
    }

    @Test
    void testLinksInMethodTableHeader() {
        var nodeUsages = assertMetaInfo(convert, 0, 0, 2);

        assertNodeUsage(typeB.getUri(), nodeUsages.getFirst(), "Datatype TypeB", 7, 12, NodeType.DATATYPE);

        assertNodeUsage(typeC.getUri(), nodeUsages.get(1), "Datatype TypeC extends TypeB", 25, 30, NodeType.DATATYPE);
    }

    @Test
    void testForFieldUsageInDecisionTable() {
        // First condition
        var usedNodes = assertMetaInfo(rule2, 0, 2, 2);

        assertNodeUsage(typeC.getUri(), usedNodes.getFirst(), "Datatype TypeC extends TypeB\nTypeB bField", 0, 6, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nString aaa", 7, 10, NodeType.FIELD);

        // Second condition
        usedNodes = assertMetaInfo(rule2, 1, 2, 1);

        assertNodeUsage(typeC.getUri(), usedNodes.getFirst(), "Datatype TypeC extends TypeB\nCarType[] carTypes", 0, 8, NodeType.FIELD);

        // test return cell
        usedNodes = assertMetaInfo(rule2, 2, 2, 2);

        assertNodeUsage(typeB.getUri(), usedNodes.getFirst(), "Datatype TypeB\nTypeB (String aaa)", 4, 9, NodeType.DATATYPE);

        assertNodeUsage(usedNodes.get(1), "String res", 10, 13, NodeType.FIELD);
    }

    @Test
    void testForFieldUsageInDecisionTable3() {
        // First condition
        var usedNodes = assertMetaInfo(rule3, 0, 2, 2);

        assertNodeUsage(typeC.getUri(), usedNodes.getFirst(), "Datatype TypeC extends TypeB\nTypeB bField", 0, 6, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nString aaa", 7, 10, NodeType.FIELD);

        // Second condition
        usedNodes = assertMetaInfo(rule3, 1, 2, 1);

        assertNodeUsage(typeC.getUri(), usedNodes.getFirst(), "Datatype TypeC extends TypeB\nCarType[] carTypes", 0, 8, NodeType.FIELD);

        // test return cell
        usedNodes = assertMetaInfo(rule3, 2, 2, 2);

        assertNodeUsage(typeB.getUri(), usedNodes.getFirst(), "Datatype TypeB\nTypeB (String aaa)", 0, 5, NodeType.DATATYPE);

        assertNodeUsage(usedNodes.get(1), "String res", 6, 9, NodeType.FIELD);
    }

    @Test
    void testForFieldUsageInDecisionTable4() {
        // First condition
        var usedNodes = assertMetaInfo(rule4, 0, 2, 2);

        assertNodeUsage(typeC.getUri(), usedNodes.getFirst(), "Datatype TypeC extends TypeB\nTypeB bField", 0, 6, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nString aaa", 7, 10, NodeType.FIELD);

        // Second condition
        usedNodes = assertMetaInfo(rule4, 1, 2, 1);

        assertNodeUsage(typeC.getUri(), usedNodes.getFirst(), "Datatype TypeC extends TypeB\nCarType[] carTypes", 0, 8, NodeType.FIELD);

        // test return cell
        usedNodes = assertMetaInfo(rule4, 2, 2, 3);

        assertNodeUsage(typeB.getUri(), usedNodes.getFirst(), "Datatype TypeB\nTypeB (String aaa)", 0, 5, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nString aaa", 6, 9, NodeType.FIELD);

        assertNodeUsage(usedNodes.get(2), "String res", 10, 13, NodeType.FIELD);
    }

    @Test
    void testForMixedNodeUsageInMethod1Table() {
        // Header line
        var usedNodes = assertMetaInfo(method1, 0, 0, 1);

        assertNodeUsage(typeC.getUri(), usedNodes.getFirst(), "Datatype TypeC extends TypeB", 22, 27, NodeType.DATATYPE);

        // First line of method body: the text "additional" takes the field aaa of the first element of dataB
        usedNodes = assertMetaInfo(method1, 0, 1, 3);

        assertNodeUsage(usedNodes.getFirst(), "java.lang\nclass String", 0, 6, NodeType.OTHER);

        assertNodeUsage(dataB.getUri(), usedNodes.get(1), "Data TypeB dataB", 20, 25, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(2), "Datatype TypeB\nString aaa", 29, 32, NodeType.FIELD);

        // Return cell
        usedNodes = assertMetaInfo(method1, 0, 2, 5);

        assertNodeUsage(typeB.getUri(), usedNodes.getFirst(), "Datatype TypeB\nTypeB (String aaa)", 11, 16, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nString aaa", 24, 27, NodeType.FIELD);

        assertNodeUsage(convert.getUri(), usedNodes.get(2), "TypeB[][] convert(TypeC[][] param)", 30, 37, NodeType.RULE);

        assertNodeUsage(typeC.getUri(), usedNodes.get(3), "TypeC[][] param", 38, 43, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(4), "Datatype TypeB\nString aaa", 51, 54, NodeType.FIELD);
    }

    @Test
    void testForMixedNodeUsageInMethod3Table() {
        // First line of method body: the text "additional" takes the field aaa of the first element of dataB
        var usedNodes = assertMetaInfo(method3, 0, 1, 3);

        assertNodeUsage(usedNodes.getFirst(), "java.lang\nclass String", 0, 6, NodeType.OTHER);

        assertNodeUsage(dataB.getUri(), usedNodes.get(1), "Data TypeB dataB", 20, 25, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(2), "Datatype TypeB\nString aaa", 29, 32, NodeType.FIELD);

        // Return cell
        usedNodes = assertMetaInfo(method3, 0, 2, 5);

        assertNodeUsage(typeB.getUri(), usedNodes.getFirst(), "Datatype TypeB\nTypeB (String aaa)", 7, 12, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nString aaa", 20, 23, NodeType.FIELD);

        assertNodeUsage(convert.getUri(), usedNodes.get(2), "TypeB[][] convert(TypeC[][] param)", 26, 33, NodeType.RULE);

        assertNodeUsage(typeC.getUri(), usedNodes.get(3), "TypeC[][] param", 34, 39, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(4), "Datatype TypeB\nString aaa", 47, 50, NodeType.FIELD);
    }

    @Test
    void testForMixedNodeUsageInMethod4Table() {
        // First line of method body: the text "additional" takes the field aaa of the first element of dataB
        var usedNodes = assertMetaInfo(method4, 0, 1, 3);

        assertNodeUsage(usedNodes.getFirst(), "java.lang\nclass String", 0, 6, NodeType.OTHER);

        assertNodeUsage(dataB.getUri(), usedNodes.get(1), "Data TypeB dataB", 20, 25, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(2), "Datatype TypeB\nString aaa", 29, 32, NodeType.FIELD);

        // Return cell
        usedNodes = assertMetaInfo(method4, 0, 2, 6);

        assertNodeUsage(typeB.getUri(), usedNodes.getFirst(), "Datatype TypeB\nTypeB (String aaa)", 8, 13, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nString aaa", 14, 17, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(2), "Datatype TypeB\nString aaa", 25, 28, NodeType.FIELD);

        assertNodeUsage(convert.getUri(), usedNodes.get(3), "TypeB[][] convert(TypeC[][] param)", 31, 38, NodeType.RULE);

        assertNodeUsage(typeC.getUri(), usedNodes.get(4), "TypeC[][] param", 39, 44, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(5), "Datatype TypeB\nString aaa", 52, 55, NodeType.FIELD);
    }

    /**
     * This method tests:
     * <ol>
     * <li>Description and url for CustomSpreadsheetResult type</li>
     * <li>Description above '=' symbol</li>
     * <li>Reference to other spreadsheet</li>
     * <li>Description for the field of <i>other</i> custom spreadsheet result</li>
     * <li>Description for the field of <i>current</i> spreadsheet referenced by <i>column name</i> only</li>
     * <li>Description for the field of <i>current</i> spreadsheet referenced by <i>column name and row name</i></li>
     * </ol>
     */
    @Test
    void testDescriptionInSpreadsheetAssetsCompare() {
        // Variable declaration: "AssetsCalc2012 : SpreadsheetResultTotalAssets"
        var nodeUsages = assertMetaInfo(assetsCompare, 0, 2, 1);

        assertNodeUsage(totalAssets.getUri(), nodeUsages.getFirst(), "Spreadsheet TotalAssets", 17, 45, NodeType.DATATYPE);

        // AssetsCalc2012
        nodeUsages = assertMetaInfo(assetsCompare, 1, 2, 2);
        // '=' symbol
        assertNodeUsage(nodeUsages.getFirst(), "Cell type: SpreadsheetResultTotalAssets", 0, 1, NodeType.OTHER);

        assertNodeUsage(totalAssets.getUri(), nodeUsages.get(1), "SpreadsheetResultTotalAssets TotalAssets()", 2, 13, NodeType.RULE);

        // TotalAssets2012
        nodeUsages = assertMetaInfo(assetsCompare, 1, 3, 3);

        assertNodeUsage(nodeUsages.getFirst(), "Cell type: Integer", 0, 1, NodeType.OTHER);

        assertNodeUsage(nodeUsages.get(1), "SpreadsheetResultTotalAssets $AssetsCalc2012", 2, 17, NodeType.FIELD);

        assertNodeUsage(totalAssets
                .getUri(), nodeUsages.get(2), "SpreadsheetResultTotalAssets\nInteger $USDValue$Total", 18, 33, NodeType.FIELD);

        // TotalAssets2011
        assertCellType(assetsCompare, 1, 4, "java.lang.Integer");

        // Change in %
        nodeUsages = assertMetaInfo(assetsCompare, 1, 5, 4);

        assertNodeUsage(nodeUsages.getFirst(), "Cell type: Double", 0, 1, NodeType.OTHER);

        assertNodeUsage(nodeUsages.get(1), "Integer $TotalAssets2012", 9, 25, NodeType.FIELD);

        assertNodeUsage(nodeUsages.get(2), "Integer $TotalAssets2011", 28, 44, NodeType.FIELD);

        assertNodeUsage(nodeUsages.get(3), "Integer $Value$TotalAssets2011", 48, 70, NodeType.FIELD);
    }

    /**
     * This method tests:
     * <ol>
     * <li>Description for the field of <i>current</i> spreadsheet referenced by <i>row name</i> only</li>
     * <li>Description for cell ranges</li>
     * </ol>
     */
    @Test
    void testDescriptionInSpreadsheetTotalAssets() {
        // USD
        List<? extends NodeUsage> usedNodes = assertMetaInfo(totalAssets, 3, 2, 3);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: Integer", 0, 1, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(1), "Integer $Amount", 9, 16, NodeType.FIELD);

        assertNodeUsage(usedNodes.get(2), "Integer $Exchange Rate", 19, 33, NodeType.FIELD);

        // Total
        usedNodes = assertMetaInfo(totalAssets, 3, 7, 2);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: Integer", 0, 1, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(1), "Integer[] $USD:$GLD", 6, 15, NodeType.FIELD);
    }

    /**
     * This method tests:
     * <ol>
     * <li>Link to other custom spreadsheet table from the field exists</li>
     * <li>Description for the field of other non-custom spreadsheet result</li>
     * </ol>
     */
    @Test
    void testDescriptionInSpreadsheetMiscAssets() {
        // TotalAssets1
        List<? extends NodeUsage> usedNodes = assertMetaInfo(miscAssets, 1, 2, 3);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: Integer", 0, 1, NodeType.OTHER);

        assertNodeUsage(totalAssets.getUri(), usedNodes.get(1), "SpreadsheetResultTotalAssets totalAssets1", 2, 14, NodeType.FIELD);

        assertNodeUsage(totalAssets
                .getUri(), usedNodes.get(2), "SpreadsheetResultTotalAssets\nInteger $USDValue$Total", 15, 30, NodeType.FIELD);

        // TotalAssets2
        usedNodes = assertMetaInfo(miscAssets, 1, 3, 3);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: Integer", 0, 1, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(1), "SpreadsheetResult totalAssets2", 2, 14, NodeType.FIELD);

        assertNodeUsage(totalAssets
                .getUri(), usedNodes.get(2), "SpreadsheetResultTotalAssets\nInteger $USDValue$Total", 15, 30, NodeType.FIELD);
    }

    @Test
    void testTransposedDataTypeTable() {
        var nodeUsages = assertMetaInfo(typeCTransposed, 0, 0, 1);

        assertNodeUsage(typeB.getUri(), nodeUsages.getFirst(), "Datatype TypeB", 33, 38, NodeType.DATATYPE);

        nodeUsages = assertMetaInfo(typeCTransposed, 0, 1, 1);

        assertNodeUsage(typeB.getUri(), nodeUsages.getFirst(), "Datatype TypeB", 0, 5, NodeType.DATATYPE);

        nodeUsages = assertMetaInfo(typeCTransposed, 1, 1, 1);

        assertNodeUsage(typeB.getUri(), nodeUsages.getFirst(), "Datatype TypeB", 0, 5, NodeType.DATATYPE);

        nodeUsages = assertMetaInfo(typeCTransposed, 2, 1, 1);

        assertNodeUsage(carType.getUri(), nodeUsages.getFirst(), "Datatype CarType <String>", 0, 7, NodeType.DATATYPE);
    }

    @Test
    void testAliasTable() {
        var metaInfoReader = carType.getMetaInfoReader();
        var gridTable = carType.getGridTable();

        var cell = gridTable.getCell(0, 0);
        assertNull(metaInfoReader.getMetaInfo(cell.getAbsoluteRow(), cell.getAbsoluteColumn()));

        assertCellType(carType, 0, 1, "java.lang.String");
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForFirstStep() {
        var usedNodes = assertMetaInfo(constructors, 1, 2, 6);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: TypeC", 0, 1, NodeType.OTHER);

        assertNodeUsage(typeC
                .getUri(), usedNodes.get(1), "Datatype TypeC extends TypeB\nTypeC (String aaa, TypeB bField, TypeB[] bArray, CarType[] carTypes)", 6, 11, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(2), "Datatype TypeB\nTypeB (String aaa)", 23, 28, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(3), "Datatype TypeB", 38, 43, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(4), "Datatype TypeB\nTypeB ()", 51, 56, NodeType.DATATYPE);

        assertNodeUsage(usedNodes.get(5), "java.lang\nclass String", 61, 67, NodeType.OTHER);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForSecondStep() {
        var usedNodes = assertMetaInfo(constructors, 1, 3, 2);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: CarType[]", 0, 1, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(1), "TypeC $TypeC", 2, 8, NodeType.FIELD);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForThirdStep() {
        var usedNodes = assertMetaInfo(constructors, 1, 4, 3);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: CarType[]", 0, 1, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(1), "TypeC $TypeC", 2, 8, NodeType.FIELD);

        assertNodeUsage(typeC.getUri(), usedNodes.get(2), "Datatype TypeC extends TypeB\nCarType[] carTypes", 9, 17, NodeType.FIELD);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForFourthStep() {
        var usedNodes = assertMetaInfo(constructors, 1, 5, 2);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: BigDecimal", 0, 1, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(1), "java.math\nBigDecimal (double p0)", 6, 16, NodeType.OTHER);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForFifthStep() {
        var usedNodes = assertMetaInfo(constructors, 1, 6, 2);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: SimpleDateFormat", 0, 1, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(1), "java.text\nSimpleDateFormat (String p0)", 6, 32, NodeType.OTHER);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForS6Step() {
        var usedNodes = assertMetaInfo(constructors, 1, 7, 2);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: TypeB", 0, 1, NodeType.OTHER);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nTypeB ()", 2, 7, NodeType.DATATYPE);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForS7Step() {

        var usedNodes = assertMetaInfo(constructors, 1, 8, 2);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: TypeB", 0, 1, NodeType.OTHER);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nTypeB (String aaa)", 2, 7, NodeType.DATATYPE);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForS8Step() {

        var usedNodes = assertMetaInfo(constructors, 1, 9, 3);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: TypeB", 0, 1, NodeType.OTHER);

        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nTypeB (String aaa)", 2, 7, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(2), "Datatype TypeB\nString aaa", 8, 11, NodeType.FIELD);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForS9Step() {
        var usedNodes = assertMetaInfo(constructors, 1, 10, 8);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: TypeCTransposed", 0, 1, NodeType.OTHER);

        assertNodeUsage(typeCTransposed
                .getUri(), usedNodes.get(1), "Datatype TypeCTransposed extends TypeB\nTypeCTransposed (TypeB bField, TypeB[] bArray, String aaa)", 8, 23, NodeType.DATATYPE);

        assertNodeUsage(typeCTransposed
                .getUri(), usedNodes.get(2), "Datatype TypeCTransposed extends TypeB\nTypeB bField", 24, 30, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(3), "Datatype TypeB\nTypeB (String aaa)", 33, 38, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(4), "Datatype TypeB\nString aaa", 39, 42, NodeType.FIELD);

        assertNodeUsage(typeCTransposed
                .getUri(), usedNodes.get(5), "Datatype TypeCTransposed extends TypeB\nTypeB[] bArray", 52, 58, NodeType.FIELD);

        assertNodeUsage(typeB.getUri(), usedNodes.get(6), "Datatype TypeB", 65, 70, NodeType.DATATYPE);

        assertNodeUsage(typeB.getUri(), usedNodes.get(7), "Datatype TypeB\nString aaa", 75, 78, NodeType.FIELD);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForS10Step() {
        var usedNodes = assertMetaInfo(constructors, 1, 11, 3);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: Object", 0, 1, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(1), "java.lang\n" + "class String", 11, 17, NodeType.OTHER);

        assertNodeUsage(usedNodes.get(2), "java.lang\n" + "class Integer", 30, 37, NodeType.OTHER);
    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForS11Step() {
        var usedNodes = assertMetaInfo(constructors, 1, 12, 2);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: SpreadsheetResultmySpr", 0, 1, NodeType.OTHER);

        // = new SRmySpr   () covers the type name without the spaces before the brackets
        assertNodeUsage(usedNodes.get(1), "org.openl.rules.calc\n" + "SpreadsheetResultmySpr ()", 6, 13, NodeType.OTHER);

    }

    @Test
    void testConstructorsMetaInformation_FormulaColumnForS12Step() {
        var usedNodes = assertMetaInfo(constructors, 1, 13, 2);

        assertNodeUsage(usedNodes.getFirst(), "Cell type: TypeB", 0, 1, NodeType.OTHER);
        assertNodeUsage(typeB.getUri(), usedNodes.get(1), "Datatype TypeB\nTypeB ()", 8, 13, NodeType.DATATYPE);
    }

    @Test
    void testArrayBoundNodeMetaInformation() {
        var usedNodes = assertMetaInfo(arrayNodeHints, 1, 2, 2);

        assertNodeUsage(typeC.getUri(), usedNodes.get(1), "Datatype TypeC extends TypeB", 6, 11, NodeType.DATATYPE);

        usedNodes = assertMetaInfo(arrayNodeHints, 1, 3, 2);

        assertNodeUsage(typeC.getUri(), usedNodes.get(1), "Datatype TypeC extends TypeB", 6, 37, NodeType.DATATYPE);

        usedNodes = assertMetaInfo(arrayNodeHints, 1, 4, 2);

        assertNodeUsage(usedNodes.get(1), "java.text\nclass SimpleDateFormat", 6, 32, NodeType.OTHER);

        usedNodes = assertMetaInfo(arrayNodeHints, 1, 5, 3);

        assertNodeUsage(typeC.getUri(), usedNodes.get(1), "Datatype TypeC extends TypeB", 6, 11, NodeType.DATATYPE);

        usedNodes = assertMetaInfo(arrayNodeHints, 1, 6, 3);

        assertNodeUsage(usedNodes.get(1), "java.lang\nclass String", 6, 12, NodeType.OTHER);

        usedNodes = assertMetaInfo(arrayNodeHints, 1, 7, 2);

        assertNodeUsage(usedNodes.get(1), "java.lang\n@interface Override", 6, 14, NodeType.OTHER);

        usedNodes = assertMetaInfo(arrayNodeHints, 1, 8, 2);

        assertNodeUsage(usedNodes.get(1), "java.lang\ninterface Runnable", 6, 14, NodeType.OTHER);

        usedNodes = assertMetaInfo(arrayNodeHints, 1, 9, 3);

        assertNodeUsage(typeC.getUri(), usedNodes.get(1), "Datatype TypeC extends TypeB", 3, 8, NodeType.DATATYPE);
    }

    @Test
    void testTernaryOp() {
        var usedNodes = assertMetaInfo(ternaryOpHints, 1, 2, 4);

        assertNodeUsage(usedNodes.get(1), "org.openl.rules.calc\nclass SpreadsheetResult", 16, 33, NodeType.OTHER);

        usedNodes = assertMetaInfo(ternaryOpHints, 1, 3, 4);

        assertNodeUsage(usedNodes.get(1), "org.openl.rules.calc\nclass SpreadsheetResult", 9, 26, NodeType.OTHER);
    }

    @Test
    void testTernaryOpStep3() {
        var usedNodes = assertMetaInfo(ternaryOpHints, 1, 4, 7);

        assertNodeUsage(usedNodes.get(1), "org.openl.rules.calc\nclass SpreadsheetResult", 11, 28, NodeType.OTHER);
        assertNodeUsage(methodFoo.getUri(), usedNodes.get(2), "Object Foo(Object object)", 30, 33, NodeType.RULE);
        assertNodeUsage(usedNodes.get(3), "String spreadsheetResult", 34, 51, NodeType.FIELD);
        assertNodeUsage(usedNodes.get(4), "org.openl.rules.calc\nclass SpreadsheetResult", 57, 74, NodeType.OTHER);
        assertNodeUsage(methodFoo.getUri(), usedNodes.get(5), "Object Foo(Object object)", 76, 79, NodeType.RULE);
        assertNodeUsage(usedNodes.get(6), "String spreadsheetResult", 80, 97, NodeType.FIELD);
    }

    @Test
    void testMain() {
        var usedNodes = assertMetaInfo(main, 1, 2, 3);
        assertNodeUsage(mySpr1.getUri(), usedNodes.get(1), "String mySpr1(String x)", 2, 8, NodeType.RULE);
    }

    @Test
    void testMainStep2() {
        var usedNodes = assertMetaInfo(main, 1, 3, 2);
        assertNodeUsage(mySpr1.getUri(), usedNodes.getFirst(), "String mySpr1(String x)", 2, 8, NodeType.RULE);
        assertNodeUsage(usedNodes.get(1), "java.lang\nclass String", 13, 19, NodeType.OTHER);
    }

    @Test
    void testDTArraysTab() {
        var usedNodes = assertMetaInfo(tabs, 1, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs, 1, 3, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        assertMetaInfo(tabs, 2, 2, 0);
        assertMetaInfo(tabs, 2, 3, 0);
    }

    @Test
    void testDTArraysTab1() {
        var usedNodes = assertMetaInfo(tabs1, 1, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs1, 2, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        assertMetaInfo(tabs1, 3, 2, 0);
    }

    @Test
    void testDTArraysTab1t() {
        var usedNodes = assertMetaInfo(tabs1t, 1, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs1t, 1, 3, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        assertMetaInfo(tabs1t, 1, 4, 0);
    }

    @Test
    void testDTArraysTab2() {
        var usedNodes = assertMetaInfo(tabs2, 1, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs2, 1, 3, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs2, 2, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs2, 2, 3, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        assertMetaInfo(tabs2, 3, 2, 0);
        assertMetaInfo(tabs2, 3, 3, 0);
    }

    @Test
    void testDTArraysTab2t() {
        var usedNodes = assertMetaInfo(tabs2t, 1, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs2t, 1, 3, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        assertMetaInfo(tabs2t, 1, 4, 0);
        assertMetaInfo(tabs2t, 1, 5, 0);
    }

    @Test
    void testDTArraysTab4() {
        var usedNodes = assertMetaInfo(tabs4, 1, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs4, 2, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs4, 3, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs4, 4, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        assertMetaInfo(tabs4, 5, 2, 0);
    }

    @Test
    void testDTArraysTab4t() {
        var usedNodes = assertMetaInfo(tabs4t, 1, 2, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs4t, 1, 3, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs4t, 1, 4, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        usedNodes = assertMetaInfo(tabs4t, 1, 5, 1);
        assertNodeUsage(tab.getUri(), usedNodes.getFirst(), "String Tab(String componentID)", 1, 4, NodeType.RULE);
        assertMetaInfo(tabs4t, 1, 6, 0);
    }

    @Test
    void testDTLink() {
        var usedNodes = assertMetaInfo(myDatatypeRule, 1, 3, 1);
        assertNodeUsage(myDatatype.getUri(), usedNodes.getFirst(), "Datatype MyDatatype\nMyDatatype ()", 6, 16, NodeType.DATATYPE);
    }

    @Test
    void testDTCondition2Columns() {
        var usedNodes = assertMetaInfo(myRule, 1, 3, 1);
        assertNodeUsage(alias2.getUri(), usedNodes.getFirst(), "Datatype Alias2 <String>", 0, 6, NodeType.DATATYPE);

        usedNodes = assertMetaInfo(myRule, 0, 3, 1);
        assertNodeUsage(alias1.getUri(), usedNodes.getFirst(), "Datatype Alias1 <String>", 0, 6, NodeType.DATATYPE);
    }

    @Test
    void testConstantsHints() {
        var usedNodes = assertMetaInfo(checkApplications, 1, 3, 1);
        assertNodeUsage(constant1.getUri(), usedNodes.getFirst(), "String ve_VALIDATION_RULE_NOT_FOUND = Not found", 0, 28, NodeType.OTHER);

        usedNodes = assertMetaInfo(myDatatype1, 2, 1, 1);
        assertNodeUsage(constant1
                .getUri(), usedNodes.getFirst(), "String ve_VALIDATION_RULE_NOT_FOUND = Not found", 0, 28, NodeType.OTHER);
    }

    @Test
    void testSprSimpleRetTypes() {
        assertCellType(sprSimpleRetType1, 2, 2, "org.openl.rules.helpers.DoubleRange");
        assertCellType(sprSimpleRetType2, 2, 2, "java.lang.Double");
        assertCellType(sprSimpleRetType3, 2, 2, "java.util.Date");
    }

    private static void assertCellType(TableSyntaxNode node, int column, int row, String type) {
        var metaInfoReader = node.getMetaInfoReader();
        var cell = node.getGridTable().getCell(column, row);
        var cellMetaInfo = metaInfoReader.getMetaInfo(cell.getAbsoluteRow(), cell.getAbsoluteColumn());
        assertNotNull(cellMetaInfo);
        assertFalse(CellMetaInfo.isCellContainsNodeUsages(cellMetaInfo));
        assertEquals(type, cellMetaInfo.getDataType().getName());
        assertFalse(cellMetaInfo.isMultiValue());
    }

    private static List<? extends NodeUsage> assertMetaInfo(TableSyntaxNode node, int column, int row, int size) {
        var metaInfoReader = node.getMetaInfoReader();
        var cell = node.getGridTable().getCell(column, row);
        cell = cell.getTopLeftCellFromRegion();
        var cellMetaInfo = metaInfoReader.getMetaInfo(cell.getAbsoluteRow(), cell.getAbsoluteColumn());
        if (size > 0) {
            assertNotNull(cellMetaInfo);
            assertEquals("java.lang.String", cellMetaInfo.getDataType().getName());
        }
        List<? extends NodeUsage> usedNodes = cellMetaInfo != null ? cellMetaInfo.getUsedNodes()
                : List.of();
        if (usedNodes == null) {
            usedNodes = List.of();
        }
        // A text in quotes refers to nothing by itself: a screen tells what it stands for, so it is left out here.
        usedNodes = usedNodes.stream()
                .filter(usage -> !(usage instanceof StringLiteralUsage))
                .toList();
        assertEquals(size, usedNodes.size());
        return usedNodes;
    }

    private static void assertNodeUsage(NodeUsage nodeUsage, String descr, int start, int end, NodeType nodeType) {
        assertNull(nodeUsage.getUri());
        assertEquals(descr, nodeUsage.getDescription());
        assertEquals(start, nodeUsage.getStart());
        assertEquals(end, nodeUsage.getEnd());
        assertEquals(nodeType, nodeUsage.getNodeType());
    }

    private static void assertNodeUsage(String uri, NodeUsage nodeUsage, String descr, int start, int end, NodeType nodeType) {
        assertEquals(uri, nodeUsage.getUri());
        assertEquals(descr, nodeUsage.getDescription());
        assertEquals(start, nodeUsage.getStart());
        assertEquals(end, nodeUsage.getEnd());
        assertEquals(nodeType, nodeUsage.getNodeType());
    }

}
