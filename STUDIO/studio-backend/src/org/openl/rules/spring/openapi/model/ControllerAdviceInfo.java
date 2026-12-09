package org.openl.rules.spring.openapi.model;

import io.swagger.v3.oas.models.responses.ApiResponses;
import lombok.Getter;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.method.HandlerTypePredicate;

/**
 * Information holder for beans annotated with {@link org.springframework.web.bind.annotation.ControllerAdvice}
 */
public class ControllerAdviceInfo {

    @Getter
    private final Object controllerAdvice;
    @Getter
    private final ApiResponses apiResponses = new ApiResponses();
    private final HandlerTypePredicate handlerTypePredicate;

    public ControllerAdviceInfo(Object controllerAdvice) {
        this.controllerAdvice = controllerAdvice;
        this.handlerTypePredicate = createHandlerTypePredicate(controllerAdvice);
    }

    /**
     * Tells whether the advice handles the errors of the given controller type.
     * <p>
     * An advice that names no base packages, assignable types or annotations applies to every controller.
     */
    public boolean appliesTo(Class<?> handlerType) {
        return handlerTypePredicate.test(handlerType);
    }

    private static HandlerTypePredicate createHandlerTypePredicate(Object bean) {
        var beanType = ClassUtils.getUserClass(bean);
        var controllerAdvice = AnnotatedElementUtils.findMergedAnnotation(beanType, ControllerAdvice.class);
        if (controllerAdvice == null) {
            return HandlerTypePredicate.forAnyHandlerType();
        }
        return HandlerTypePredicate.builder()
                .basePackage(controllerAdvice.basePackages())
                .basePackageClass(controllerAdvice.basePackageClasses())
                .assignableType(controllerAdvice.assignableTypes())
                .annotation(controllerAdvice.annotations())
                .build();
    }
}
