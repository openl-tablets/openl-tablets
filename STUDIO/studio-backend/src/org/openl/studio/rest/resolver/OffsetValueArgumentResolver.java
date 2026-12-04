package org.openl.studio.rest.resolver;

import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;

import org.openl.rules.repository.api.Offset;
import org.openl.rules.repository.api.Pageable;

/**
 * REST API {@link Offset} parameter type resolver. Resolves {@link Offset} type from {@code offset} and {@code size}
 * query parameters. Default values can be set up using {@link PaginationDefault} annotation.
 *
 * @author Vladyslav Pikus
 * @see PageValueArgumentResolver
 */
@Component
public class OffsetValueArgumentResolver extends AbstractPaginationValueArgumentResolver {

    @Override
    protected String startParameter() {
        return OFFSET_QUERY_PARAM;
    }

    @Override
    protected String startName() {
        return "offset";
    }

    @Override
    protected int defaultStart(PaginationDefault defaults) {
        return defaults.offset();
    }

    @Override
    protected Pageable pageable(int start, int size) {
        return Offset.of(start, size);
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return Offset.class.equals(parameter.getParameterType());
    }
}
