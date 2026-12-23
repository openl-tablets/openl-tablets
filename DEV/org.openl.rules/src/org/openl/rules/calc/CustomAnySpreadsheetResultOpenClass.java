package org.openl.rules.calc;

import java.util.HashSet;
import java.util.List;
import java.util.SequencedMap;
import java.util.Set;

import org.openl.rules.calc.SpreadsheetResultBeanByteCodeGenerator.FieldDescription;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;

// The type is equal by its module and name; the types merged into it only decorate the generated bean.
@SuppressWarnings("java:S2160")
public class CustomAnySpreadsheetResultOpenClass extends CustomSpreadsheetResultOpenClass {

    private final Set<CustomSpreadsheetResultOpenClass> anyOpenClasses = new HashSet<>();

    public CustomAnySpreadsheetResultOpenClass(String name, XlsModuleOpenClass module, boolean spreadsheet) {
        super(name, module, spreadsheet);
    }

    @Override
    public void updateWithType(IOpenClass openClass) {
        if (openClass instanceof CustomSpreadsheetResultOpenClass class1) {
            anyOpenClasses.add(class1);
        }
        super.updateWithType(openClass);
    }

    @Override
    protected SequencedMap<String, byte[]> generateBytecode(String beanClassName, List<FieldDescription> beanFields) {
        if (anyOpenClasses.isEmpty()) {
            return super.generateBytecode(beanClassName, beanFields);
        }
        return SpreadsheetResultBeanByteCodeGenerator.byteCode(beanClassName,
                beanFields,
                new SwaggerSchemaSprBeanByteCodeDecorator(false, anyOpenClasses)::decorate);
    }

}
