package org.openl.studio.rest.resolver;

import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;

import org.openl.rules.repository.api.Page;
import org.openl.rules.repository.api.Pageable;

/**
 * REST API {@link Page} parameter type resolver. Resolves {@link Page} type from {@code page} and {@code size}
 * query parameters. Default values can be set up using {@link PaginationDefault} annotation.
 *
 * @author Vladyslav Pikus
 * @see OffsetValueArgumentResolver
 */
@Component
public class PageValueArgumentResolver extends AbstractPaginationValueArgumentResolver {

    @Override
    protected String startParameter() {
        return PAGE_QUERY_PARAM;
    }

    @Override
    protected String startName() {
        return "number";
    }

    @Override
    protected int defaultStart(PaginationDefault defaults) {
        return defaults.page();
    }

    @Override
    protected Pageable pageable(int start, int size) {
        return Page.of(start, size);
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return Page.class.equals(parameter.getParameterType());
    }
}
