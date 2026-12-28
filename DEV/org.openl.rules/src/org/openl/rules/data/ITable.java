/*
 * Created on Oct 23, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.data;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.exception.OpenLCompilationException;
import org.openl.rules.OpenlToolAdaptor;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.ILogicalTable;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.types.IOpenClass;

/**
 * @author snshor
 */
public interface ITable {

    /**
     * Finds the row object whose value in the column is the key.
     *
     * <p>Gives {@code null} when no row has the key. A column with no field holds no keys.
     */
    Object findObject(int columnIndex, String key, IBindingContext bindingContext);

    /**
     * Finds the cell that holds the key in the column, in the row of the record the key finds.
     *
     * <p>Gives {@code null} when no record has the key. It also gives {@code null} for a column nothing has looked a
     * key up in yet: the compiler indexes the keys of a column when a column of another table refers to it.
     */
    @Nullable ICell findKeyCell(int columnIndex, String key);

    String getColumnName(int n);

    /**
     * Gives the type of the field the column fills.
     *
     * <p>Gives {@code null} for a column with no field and for a column that builds the row object itself.
     */
    IOpenClass getColumnType(int n);

    int getColumnIndex(String columnName);

    Object getDataArray();

    ITableModel getDataModel();

    IGridTable getHeaderTable();

    String getName();

    int getNumberOfColumns();

    ColumnDescriptor getColumnDescriptor(int i);

    int getNumberOfRows();

    String getPrimaryIndexKey(int row);

    Integer getRowIndex(Object target);

    IGridTable getRowTable(int row);

    /**
     * Returns the first row of a record in the rows of {@link #getData()}, its title row first.
     *
     * @param index the index of the record in the data of the table
     */
    int firstRowOf(int index);

    /**
     * Returns the cells with values that a column of a Test table gives to the elements of the collections it names
     * without an index, such as {@code _res_.vehicles.make}.
     *
     * @param column   the column
     * @param testCase the index of the test case in the data of the table
     * @return the cells by the index of the element in each collection of the path, the outer collection first; the
     *         values of an array field of an element can take several cells
     */
    Map<List<Integer>, List<ICell>> elementCellsOf(ColumnDescriptor column, int testCase);

    TableSyntaxNode getTableSyntaxNode();

    Map<String, Integer> makeUniqueIndex(int idx, IBindingContext cxt);

    Collection<Object> getUniqueValues(int colIdx) throws SyntaxNodeException;

    void populate(IDataBase db, IBindingContext bindingContext);

    void preLoad(OpenlToolAdaptor ota) throws OpenLCompilationException;

    void setData(ILogicalTable dataWithHeader);

    ILogicalTable getData();

    void setModel(ITableModel dataModel);

    /**
     * Gives a row its {@code _PK_} value.
     *
     * <p>A value another row has already is not set. The table reports it as an error on the cell of the row when its
     * rows are loaded.
     *
     * <p>A row that is given another value gives up its previous one, so another row may take it.
     */
    void setPrimaryIndexKey(int row, String value);

    void clearOddDataForExecutionMode();

    XlsNodeTypes getXlsNodeType();

    String getUri();
}
