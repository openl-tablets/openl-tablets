package org.openl.rules.calc;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.SequencedMap;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.rules.calc.SpreadsheetResultBeanByteCodeGenerator.FieldDescription;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;

/**
 * This class is designed to implement a functionality of combination custom spreadsheet result types.
 *
 * @author Marat Kamalov
 */
public class CombinedSpreadsheetResultOpenClass extends CustomSpreadsheetResultOpenClass {
    private static final int MAX_LENGTH_DISPLAY_NAME = 150;
    public static final int MAX_BEANCLASSNAME_LENGTH = 200;

    private final Set<CustomSpreadsheetResultOpenClass> combinedOpenClasses = new HashSet<>();

    /** Takes the changes of the combined types; one instance, so that {@link #detach()} can remove it. */
    private final Consumer<CustomSpreadsheetResultOpenClass> onUpdate = this::notifyChanges;

    public CombinedSpreadsheetResultOpenClass(XlsModuleOpenClass module) {
        super("CombinedSpreadsheetResult", module, false);
    }

    @Override
    public boolean equals(Object o) {
        return this == o;
    }

    private void registerCustomSpreadsheetResultOpenClass(
            CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass) {
        if (customSpreadsheetResultOpenClass instanceof CombinedSpreadsheetResultOpenClass combinedSpreadsheetResultOpenClass) {
            for (CustomSpreadsheetResultOpenClass o : combinedSpreadsheetResultOpenClass.combinedOpenClasses) {
                combinedOpenClasses.add(o);
                o.addEventOnUpdateWithType(onUpdate);
            }
        } else {
            combinedOpenClasses.add(customSpreadsheetResultOpenClass);
            customSpreadsheetResultOpenClass.addEventOnUpdateWithType(onUpdate);
        }
    }

    @Override
    protected SequencedMap<String, byte[]> generateBytecode(String beanClassName, List<FieldDescription> beanFields) {
        if (combinedOpenClasses.isEmpty()) {
            return super.generateBytecode(beanClassName, beanFields);
        }
        return SpreadsheetResultBeanByteCodeGenerator.byteCode(beanClassName,
                beanFields,
                new SwaggerSchemaSprBeanByteCodeDecorator(true, combinedOpenClasses)::decorate);
    }

    @Override
    public void addEventOnUpdateWithType(Consumer<CustomSpreadsheetResultOpenClass> c) {
        throw new IllegalStateException("Update is based on CustomSpreadsheetOpenClass");
    }

    /**
     * Stops following the changes of the types it combines, so that they no longer keep this type alive. The type
     * keeps the fields it has taken so far.
     */
    public void detach() {
        combinedOpenClasses.forEach(o -> o.removeEventOnUpdateWithType(onUpdate));
    }

    public void notifyChanges(CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass) {
        super.updateWithType(customSpreadsheetResultOpenClass);
    }

    public Collection<CustomSpreadsheetResultOpenClass> getCombinedTypes() {
        return Collections.unmodifiableCollection(combinedOpenClasses);
    }

    @Override
    public void updateWithType(IOpenClass openClass) {
        if (openClass instanceof CustomSpreadsheetResultOpenClass class1) {
            registerCustomSpreadsheetResultOpenClass(class1);
        }
        super.updateWithType(openClass);
    }

    @Override
    public boolean isAssignableFrom(IOpenClass ioc) {
        if (ioc instanceof CombinedSpreadsheetResultOpenClass combinedSpreadsheetResultOpenClass) {
            return getCombinedTypes().stream()
                    .map(IOpenClass::getName)
                    .collect(Collectors.toSet())
                    .containsAll(combinedSpreadsheetResultOpenClass.getCombinedTypes()
                            .stream()
                            .map(IOpenClass::getName)
                            .collect(Collectors.toSet()));
        }
        return ioc instanceof CustomSpreadsheetResultOpenClass
                && getCombinedTypes().stream().map(IOpenClass::getName).anyMatch(e -> e.equals(ioc.getName()));
    }

    /**
     * Convert this type to a type belongs to provided module.
     *
     * @return converted type
     */
    @Override
    public CustomSpreadsheetResultOpenClass convertToModuleType(ModuleOpenClass module, boolean register) {
        if (getModule() != module) {
            if (register) {
                throw new IllegalStateException("Not supported for combined spreadsheet result type.");
            }
            var customSpreadsheetResultOpenClasses = getCombinedTypes().stream()
                    .map(((XlsModuleOpenClass) module)::toModuleType)
                    .filter(CustomSpreadsheetResultOpenClass.class::isInstance)
                    .map(CustomSpreadsheetResultOpenClass.class::cast)
                    .toArray(CustomSpreadsheetResultOpenClass[]::new);
            var type = ((XlsModuleOpenClass) module)
                    .buildOrGetCombinedSpreadsheetResult(customSpreadsheetResultOpenClasses);
            type.setMetaInfo(getMetaInfo());
            return type;
        }
        return this;
    }

    @Override
    protected String getBeanClassName() {
        if (beanClassName == null) {
            synchronized (this) {
                if (beanClassName == null) {
                    var name = getCombinedTypes().stream()
                            .map(CustomSpreadsheetResultOpenClass::getName)
                            .map(this::spreadsheetResultNameToBeanName)
                            .sorted()
                            .distinct()
                            .collect(Collectors.joining());
                    name = getModule().generateUniqueCombinedSpreadsheetResultClassName(name);
                    if (name.length() > MAX_BEANCLASSNAME_LENGTH) {
                        name = "CombinedType" + getModule().getCombinedSpreadsheetResultOpenClassesCounter()
                                .incrementAndGet();
                    }
                    beanClassName = getModule().getGlobalTableProperties()
                            .getSpreadsheetResultPackage() + ".combined." + name;
                }
            }
        }
        return beanClassName;
    }

    @Override
    public String getName() {
        var sb = new StringBuilder();
        var types = getCombinedTypes().stream()
                .distinct()
                .sorted(Comparator.comparing(CustomSpreadsheetResultOpenClass::getName))
                .toList();
        for (CustomSpreadsheetResultOpenClass c : types) {
            if (!sb.isEmpty()) {
                sb.append(" & ");
            }
            sb.append(Spreadsheet.SPREADSHEETRESULT_SHORT_TYPE_PREFIX)
                    .append(c.getName().substring(Spreadsheet.SPREADSHEETRESULT_TYPE_PREFIX.length()));
        }
        return sb.toString();
    }

    @Override
    public String getDisplayName(int mode) {
        var name = getName();
        var f = false;
        var c = 0L;
        if (name.length() > MAX_LENGTH_DISPLAY_NAME) {
            // Cut after the last type that fits, or after the first type when even that one is too long.
            var end = name.lastIndexOf('&', MAX_LENGTH_DISPLAY_NAME - 1);
            if (end < 0) {
                end = name.indexOf('&');
            }
            if (end > 0) {
                name = name.substring(0, end);
                f = true;
                c = name.chars().filter(ch -> ch == '&').count() + 1;
            }
        }
        if (f) {
            return name + "&...(" + (getCombinedTypes().size() - c) + ") more";
        }
        return name;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this);
    }
}
