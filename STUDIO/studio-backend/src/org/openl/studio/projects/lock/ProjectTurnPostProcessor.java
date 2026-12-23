package org.openl.studio.projects.lock;

import lombok.RequiredArgsConstructor;
import org.springframework.aop.framework.AbstractAdvisingBeanPostProcessor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Bean post-processor that applies {@link ProjectTurnInterceptor} to methods annotated with {@link InProjectTurn}.
 *
 * <p>The turn is taken before anything else an operation holds. A request that waits for its turn must not hold up the
 * writes of the request it waits for.
 */
@Component
@RequiredArgsConstructor
public class ProjectTurnPostProcessor extends AbstractAdvisingBeanPostProcessor implements InitializingBean {

    private final transient ProjectTurnInterceptor projectTurnInterceptor;

    @Override
    public void afterPropertiesSet() {
        setProxyTargetClass(true);
        setBeforeExistingAdvisors(true);
        this.advisor = new DefaultPointcutAdvisor(
                new AnnotationMatchingPointcut(null, InProjectTurn.class, true),
                projectTurnInterceptor
        );
    }
}
