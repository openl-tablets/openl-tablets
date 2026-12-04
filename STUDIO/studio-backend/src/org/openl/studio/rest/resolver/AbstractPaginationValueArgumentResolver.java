package org.openl.studio.rest.resolver;

import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import org.openl.rules.repository.api.Pageable;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.util.StringUtils;

/**
 * An abstract REST API {@link Pageable} type resolver.
 *
 * @author Vladyslav Pikus
 * @see OffsetValueArgumentResolver
 * @see PageValueArgumentResolver
 */
public abstract class AbstractPaginationValueArgumentResolver implements HandlerMethodArgumentResolver {

    static final String PAGE_QUERY_PARAM = "page";
    static final String OFFSET_QUERY_PARAM = "offset";
    static final String PAGE_SIZE_QUERY_PARAM = "size";
    static final String UNPAGED_QUERY_PARAM = "unpaged";
    static final int DEFAULT_PAGE_SIZE = 20;

    @Override
    public Object resolveArgument(MethodParameter parameter,
                                  ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest,
                                  WebDataBinderFactory binderFactory) {
        // Check unpaged first - if true, return unpaged regardless of defaults
        if (isUnpagedRequest(webRequest)) {
            validateUnpagedNotCombinedWithOtherParams(webRequest);
            return Pageable.unpaged();
        }
        validateQueryParameters(webRequest);
        return handleValue(parameter, webRequest);
    }

    private boolean isUnpagedRequest(NativeWebRequest webRequest) {
        var unpaged = webRequest.getParameter(UNPAGED_QUERY_PARAM);
        return "true".equalsIgnoreCase(unpaged);
    }

    private void validateUnpagedNotCombinedWithOtherParams(NativeWebRequest webRequest) {
        if (hasQueryParam(webRequest, PAGE_QUERY_PARAM) ||
                hasQueryParam(webRequest, OFFSET_QUERY_PARAM) ||
                hasQueryParam(webRequest, PAGE_SIZE_QUERY_PARAM)) {
            throw new BadRequestException("unpaged.combined.message");
        }
    }

    private Pageable handleValue(MethodParameter parameter, NativeWebRequest webRequest) {
        var defaults = parameter.getParameterAnnotation(PaginationDefault.class);
        var defaultStart = 0;
        var defaultSize = DEFAULT_PAGE_SIZE;
        if (defaults != null) {
            defaultStart = defaultStart(defaults);
            if (defaultStart < 0) {
                throw new IllegalStateException(
                        "Invalid default page %s configured for method '%s'. Must not be less than zero.".formatted(
                                startName(),
                                parameter.getMethod()));
            }
            defaultSize = getDefaultPageSize(parameter, defaults);
        }
        var start = parseParameter(webRequest, startParameter(), 0);
        var size = parseParameter(webRequest, PAGE_SIZE_QUERY_PARAM, 1);
        if (defaults == null && size == null && start == null) {
            return Pageable.unpaged();
        }
        return pageable(start != null ? start : defaultStart, size != null ? size : defaultSize);
    }

    /** The query parameter the page starts at. */
    protected abstract String startParameter();

    /** What the start of the page is called in the message about a wrong default. */
    protected abstract String startName();

    /** The start of the page the annotation sets by default. */
    protected abstract int defaultStart(PaginationDefault defaults);

    protected abstract Pageable pageable(int start, int size);

    private Integer parseParameter(NativeWebRequest webRequest, String parameterName, int min) {
        var value = webRequest.getParameter(parameterName);
        if (value == null || value.isBlank()) {
            return null;
        }
        value = value.trim();
        try {
            var parsed = Integer.parseInt(value);
            if (parsed < min) {
                throw new BadRequestException("pageable.min.query.message", new Object[]{parameterName, min});
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new BadRequestException("pageable.parse.query.message", new Object[]{parameterName, value});
        }
    }

    private int getDefaultPageSize(MethodParameter parameter, PaginationDefault defaults) {
        var size = defaults.size();
        if (size < 1) {
            var annotatedMethod = parameter.getMethod();
            throw new IllegalStateException(
                    "Invalid default page size configured for method '%s'. Must not be less than one.".formatted(
                            annotatedMethod));
        }
        return size;
    }

    private void validateQueryParameters(NativeWebRequest webRequest) {
        if (hasQueryParam(webRequest, PAGE_QUERY_PARAM) && hasQueryParam(webRequest, OFFSET_QUERY_PARAM)) {
            throw new BadRequestException("invalid.pageable.query.message");
        }
    }

    protected static boolean hasQueryParam(NativeWebRequest webRequest, String name) {
        return StringUtils.isNotBlank(webRequest.getParameter(name));
    }
}
