package org.openl.rules.lang.xls.syntax;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import lombok.Getter;

import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.syntax.impl.NaryNode;

/**
 * @author snshor
 */
public class XlsModuleSyntaxNode extends NaryNode {

    /** The imports the Environment tables of the module write, each on its cell, in the order of the tables. */
    @Getter
    private final List<IdentifierNode> importNodes;

    /** The imports of the module, each one time, with those it gets from the modules it depends on. */
    private final Set<String> imports;

    /** The source the module is read from. */
    private final IOpenSourceCodeModule module;

    /**
     * @param imports the imports the Environment tables of the module write, each on its cell. An import written two
     *                times is in the list two times.
     */
    public XlsModuleSyntaxNode(WorkbookSyntaxNode[] nodes,
                               IOpenSourceCodeModule module,
                               Collection<IdentifierNode> imports) {
        super(XlsNodeTypes.XLS_MODULE.toString(), null, nodes, module);
        this.module = module;
        this.importNodes = List.copyOf(imports);
        // Two hash sets, as before the module kept the import nodes. The binder looks for a short type name in the
        // packages in the order of this set. Another order could find another class of the same name. Keep the copy.
        // The copy sizes its table by the number of imports. A set filled one import at a time can have another size,
        // and then another order
        var written = new HashSet<String>();
        imports.forEach(node -> written.add(node.getIdentifier()));
        this.imports = new HashSet<>(written);
    }

    /**
     * The source the module is read from. A module is the root of its syntax tree, so it never takes the source of a
     * parent.
     */
    @Override
    public IOpenSourceCodeModule getModule() {
        return module;
    }

    /** The imports of the module, each one time, with those it gets from the modules it depends on. */
    public Collection<String> getImports() {
        return Collections.unmodifiableSet(imports);
    }

    /** Adds an import that the module gets from a module it depends on. */
    public void addImport(String value) {
        imports.add(value);
    }

    public WorkbookSyntaxNode[] getWorkbookSyntaxNodes() {
        return (WorkbookSyntaxNode[]) getNodes();
    }

    private TableSyntaxNode[] tableSyntaxNodes;

    public TableSyntaxNode[] getXlsTableSyntaxNodes() {
        if (tableSyntaxNodes == null) {
            buildXlsTableSyntaxNodes();
        } else {
            var expectedSize = 0;
            for (WorkbookSyntaxNode wbsn : getWorkbookSyntaxNodes()) {
                expectedSize += wbsn.getTableSyntaxNodes().length;
            }
            if (expectedSize != tableSyntaxNodes.length) {
                buildXlsTableSyntaxNodes();
            }
        }
        return tableSyntaxNodes;
    }

    private void buildXlsTableSyntaxNodes() {
        var tsnodes = new ArrayList<TableSyntaxNode>();
        for (WorkbookSyntaxNode wbsn : getWorkbookSyntaxNodes()) {
            Collections.addAll(tsnodes, wbsn.getTableSyntaxNodes());
        }
        tableSyntaxNodes = tsnodes.toArray(TableSyntaxNode.EMPTY_ARRAY);
    }

}
