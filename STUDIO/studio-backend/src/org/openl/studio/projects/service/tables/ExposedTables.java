package org.openl.studio.projects.service.tables;

import java.util.function.Predicate;
import java.util.regex.PatternSyntaxException;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.rules.lang.xls.binding.wrapper.AliasWrapperLogic;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.project.instantiation.SimpleMultiModuleInstantiationStrategy;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMember;
import org.openl.types.IOpenMethod;
import org.openl.util.ClassUtils;
import org.openl.util.StringUtils;

/**
 * The tables of a project that a service of the project exposes as its API.
 *
 * <p>The answer is the one that OpenL Rule Services give when they generate the interface of the project. The check
 * is the check of the interface generator, and it reads the same {@code rules.xml}. A project without a filter
 * exposes every rule and every Data table. No project exposes a Test table, a Run table or a table of types.
 *
 * <p>A table with the {@code id} property answers a call by that name too. A service exposes such a table when the
 * filters take one of its two names.
 *
 * <p>A filter that OpenL cannot read exposes nothing: no service of such a project starts. The list of tables still
 * answers, and the log tells the failure.
 *
 * <p>This class does not read a service class or an annotation template of {@code rules-deploy.xml}. They tell how
 * a deployment publishes the project, not which tables the project offers.
 *
 * <p>Create one for a whole list of tables. Do not share it between threads.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ExposedTables {

    private final Predicate<IOpenMember> exposed;
    private final @Nullable IOpenClass compiled;

    /**
     * Reads what the project exposes from its descriptor. It compiles nothing.
     *
     * @param compiled the class that the compilation made of the tables to ask about. It tells which Data tables
     *                 keep their getter. Without it, each Data table that the filters take counts.
     */
    public static ExposedTables of(ProjectDescriptor project, @Nullable IOpenClass compiled) {
        try {
            return new ExposedTables(SimpleMultiModuleInstantiationStrategy
                    .interfaceClassGeneratorOf(project.getModules(), false)
                    .exposedMembers(), compiled);
        } catch (PatternSyntaxException e) {
            log.warn("The filter of the exposed methods cannot be read, so no table is marked as exposed.", e);
            return new ExposedTables(member -> false, compiled);
        }
    }

    /** Whether a service of the project answers a call of the table. */
    public boolean isExposed(@Nullable TableSyntaxNode table) {
        var member = table == null ? null : table.getMember();
        return member != null && !holdsTableProperties(member) && keepsItsGetter(member)
                && (exposed.test(member) || isExposedById(table, member));
    }

    /**
     * Whether the getter of a field is the getter that a service answers with.
     *
     * <p>Data tables of the same name in different files hide each other, so the project has no getter for them. An
     * exposed rule without parameters that has the name of the getter replaces the getter.
     */
    private boolean keepsItsGetter(IOpenMember member) {
        if (compiled == null || !(member instanceof IOpenField field)) {
            return true;
        }
        try {
            compiled.getField(field.getName(), true);
        } catch (AmbiguousFieldException e) {
            return false;
        }
        var rule = compiled.getMethod(ClassUtils.getter(field.getName()), IOpenClass.EMPTY);
        return rule == null || !exposed.test(rule);
    }

    /** A rule with the {@code id} property has a second method in the module. The id is the name of that method. */
    private boolean isExposedById(TableSyntaxNode table, IOpenMember member) {
        var properties = table.getTableProperties();
        var id = properties == null ? null : properties.getId();
        return member instanceof IOpenMethod method && StringUtils.isNotBlank(id)
                && exposed.test(AliasWrapperLogic.wrapOpenMethod(method, id));
    }

    /**
     * A Properties table with a name is a field of the module, which OpenL Rule Services leave out of a service. The
     * interface generator keeps the field, so this class repeats the rule.
     */
    private static boolean holdsTableProperties(IOpenMember member) {
        var type = member.getType().getInstanceClass();
        return type != null && ITableProperties.class.isAssignableFrom(type);
    }
}
