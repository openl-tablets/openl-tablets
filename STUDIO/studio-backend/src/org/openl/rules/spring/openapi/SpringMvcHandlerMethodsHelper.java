package org.openl.rules.spring.openapi;

import java.util.Collection;
import java.util.Map;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.handler.AbstractHandlerMethodMapping;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import org.openl.util.StreamUtils;

/**
 * Spring MVC Helper
 *
 * @author Vladyslav Pikus
 */
@RequiredArgsConstructor
public class SpringMvcHandlerMethodsHelper {

    private final ApplicationContext context;

    /**
     * All Spring method handlers that the API documentation does not hide, found on the first call.
     */
    @Getter(lazy = true)
    private final Map<RequestMappingInfo, HandlerMethod> handlerMethods = findHandlerMethods();

    /**
     * All public Spring controller advice beans, found on the first call.
     */
    @Getter(lazy = true)
    private final Map<String, Object> controllerAdvices = findControllerAdvices();

    // Lombok runs a lazy initializer on the first call of its getter, after the constructor has set the context.
    @SuppressWarnings("javabugs:S2259")
    private Map<RequestMappingInfo, HandlerMethod> findHandlerMethods() {
        return context.getBeansOfType(RequestMappingHandlerMapping.class)
                .values()
                .stream()
                .map(AbstractHandlerMethodMapping::getHandlerMethods)
                .map(Map::entrySet)
                .flatMap(Collection::stream)
                .filter(e -> {
                    var handler = e.getValue();
                    return !OpenApiUtils.isHiddenApiMethod(handler.getMethod(), handler.getBeanType());
                })
                .collect(StreamUtils.toLinkedMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    // Lombok runs a lazy initializer on the first call of its getter, after the constructor has set the context.
    @SuppressWarnings("javabugs:S2259")
    private Map<String, Object> findControllerAdvices() {
        return context.getBeansWithAnnotation(ControllerAdvice.class)
                .entrySet()
                .stream()
                .filter(controller -> !OpenApiUtils.isHidden(controller.getValue().getClass()))
                .collect(StreamUtils.toLinkedMap(Map.Entry::getKey, Map.Entry::getValue));
    }

}
