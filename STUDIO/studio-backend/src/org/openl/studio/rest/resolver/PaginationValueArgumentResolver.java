package org.openl.studio.rest.resolver;

import static org.openl.studio.rest.resolver.AbstractPaginationValueArgumentResolver.OFFSET_QUERY_PARAM;
import static org.openl.studio.rest.resolver.AbstractPaginationValueArgumentResolver.hasQueryParam;

import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import org.openl.rules.repository.api.Offset;
import org.openl.rules.repository.api.Page;
import org.openl.rules.repository.api.Pageable;

/**
 * REST API {@link Pageable} parameter type resolver. Resolves {@link Offset} or {@link Page} types from {@code offset},
 * {@code page} and {@code size} query parameters. Default values can be set up using {@link PaginationDefault}
 * annotation.
 *
 * @author Vladyslav Pikus
 * @see PageValueArgumentResolver
 * @see OffsetValueArgumentResolver
 */
@Component
@RequiredArgsConstructor
public class PaginationValueArgumentResolver implements HandlerMethodArgumentResolver {

    private final OffsetValueArgumentResolver offsetValueArgResolver;
    private final PageValueArgumentResolver pageValueArgResolver;

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return Pageable.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter,
                                  ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest,
                                  WebDataBinderFactory binderFactory) {
        var resolver = hasQueryParam(webRequest, OFFSET_QUERY_PARAM) ? offsetValueArgResolver : pageValueArgResolver;
        return resolver.resolveArgument(parameter, mavContainer, webRequest, binderFactory);
    }

}
