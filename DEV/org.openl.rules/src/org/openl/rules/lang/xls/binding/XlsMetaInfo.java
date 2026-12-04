package org.openl.rules.lang.xls.binding;

import lombok.Getter;

import org.openl.meta.IMetaInfo;
import org.openl.rules.lang.xls.syntax.XlsModuleSyntaxNode;

public class XlsMetaInfo implements IMetaInfo {
    @Getter
    private final XlsModuleSyntaxNode xlsModuleNode;

    public XlsMetaInfo(XlsModuleSyntaxNode xlsModuleNode) {
        this.xlsModuleNode = xlsModuleNode;
    }

    @Override
    public String getDisplayName(int mode) {
        return null;
    }

    @Override
    public String getSourceUrl() {
        var module = xlsModuleNode.getModule();
        return module == null ? null : module.getUri();
    }

}
