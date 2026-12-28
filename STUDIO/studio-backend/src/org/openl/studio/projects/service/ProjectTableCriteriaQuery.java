package org.openl.studio.projects.service;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import lombok.Getter;
import lombok.Singular;

import org.openl.studio.projects.model.tables.TableSearchScope;
import org.openl.studio.projects.model.tables.TableSort;

/**
 * Project criteria query. Used to filter project tables in {@link AbstractProjectService}.
 *
 * @author Vladyslav Pikus
 */
public final class ProjectTableCriteriaQuery {

    @Getter
    private final Collection<String> kinds;
    private final String name;
    private final String module;
    private final String header;
    private final String text;
    private final TableSearchScope scope;
    @Getter
    private final Map<String, Object> properties;
    /**
     * Whether free-form tables take part in a search that names no kind.
     *
     * <p>They are left out by default: a table OpenL does not recognize has no signature and no properties to match
     * on, so it only adds noise to a browsing query. A search that names kinds says for itself what takes part.
     */
    @Getter
    private final boolean includeOther;
    /** The order the tables are answered in; by name unless the request asks otherwise. */
    @Getter
    private final TableSort sort;
    private final Boolean exposed;

    @lombok.Builder(builderClassName = "Builder")
    private ProjectTableCriteriaQuery(Collection<String> kinds,
                                      String name,
                                      String module,
                                      String header,
                                      String text,
                                      TableSearchScope scope,
                                      @Singular("property") Map<String, Object> properties,
                                      boolean includeOther,
                                      TableSort sort,
                                      Boolean exposed) {
        this.kinds = kinds == null ? List.of() : Collections.unmodifiableCollection(kinds);
        this.name = name;
        this.module = module;
        this.header = header;
        this.text = text;
        this.scope = scope;
        this.properties = Map.copyOf(properties);
        this.includeOther = includeOther;
        this.sort = sort == null ? TableSort.NAME : sort;
        this.exposed = exposed;
    }

    /**
     * Whether the search takes only the tables that a service of the project exposes as its API, or only the other
     * tables.
     *
     * <p>Empty means that the search takes both.
     */
    public Optional<Boolean> getExposed() {
        return Optional.ofNullable(exposed);
    }

    public Optional<String> getName() {
        return Optional.ofNullable(name);
    }

    /**
     * Module whose tables are asked for, when the search is narrowed to one.
     *
     * <p>Empty means the whole project takes part in the search.
     */
    public Optional<String> getModule() {
        return Optional.ofNullable(module);
    }

    /**
     * Text the table's header line must contain, as the table was written.
     *
     * <p>The header is the line a table starts with — its keyword, what it returns and the arguments it takes —
     * so this is what a reader searches by to find a table by its signature rather than by its name.
     */
    public Optional<String> getHeader() {
        return Optional.ofNullable(header);
    }

    /**
     * Text any cell of the table must contain.
     *
     * <p>Every cell of every table in scope is read for it, so it is the slowest thing to ask for and the only
     * one that finds a table by what is written inside it.
     */
    public Optional<String> getText() {
        return Optional.ofNullable(text);
    }

    /**
     * How wide the search reaches.
     *
     * <p>Empty means as wide as the request implies: the module it names, or the whole project when it names
     * none.
     */
    public Optional<TableSearchScope> getScope() {
        return Optional.ofNullable(scope);
    }
}
