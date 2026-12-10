package org.openl.rules.ruleservice.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.GenericApplicationContext;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.ruleservice.core.interceptors.ServiceInvocationAdviceListener;
import org.openl.rules.ruleservice.core.interceptors.ServiceMethodBeforeAdvice;
import org.openl.rules.ruleservice.core.interceptors.annotations.ServiceCallBeforeInterceptor;
import org.openl.rules.table.properties.model.PropertyModel;

class ServiceInvocationAdviceTest {

    @Test
    void refusesAServiceWithoutItsModule() {
        var serviceTarget = new Object();
        Map<Method, Method> methodMap = Map.of();
        var classLoader = getClass().getClassLoader();
        List<ServiceInvocationAdviceListener> listeners = List.of();
        var applicationContext = mock(ApplicationContext.class);
        Optional<RulesDeploy> rulesDeploy = Optional.empty();
        Optional<ProjectDescriptor> projectDescriptor = Optional.empty();

        var error = assertThrows(NullPointerException.class,
                () -> new ServiceInvocationAdvice(null,
                        serviceTarget,
                        methodMap,
                        classLoader,
                        null,
                        listeners,
                        applicationContext,
                        rulesDeploy,
                        projectDescriptor));

        assertEquals("openClass", error.getMessage());
    }

    @Test
    void closesTheSpringContextOfAServiceWhoseInterceptorCannotBeCreated() throws Exception {
        var method = Rules.class.getMethod("calculate");
        Map<Method, Method> methodMap = Map.of(method, method);
        var applicationContext = new GenericApplicationContext();
        applicationContext.refresh();
        var openClass = mock(XlsModuleOpenClass.class);
        when(openClass.getPropertyModel()).thenReturn(PropertyModel.builtIn());
        var serviceTarget = new Object();
        var classLoader = getClass().getClassLoader();
        var destroyed = ProjectConfig.DESTROYED.get();

        assertThrows(RuleServiceRuntimeException.class,
                () -> new ServiceInvocationAdvice(openClass,
                        serviceTarget,
                        methodMap,
                        classLoader,
                        ProjectConfig.class,
                        List.of(),
                        applicationContext,
                        Optional.empty(),
                        Optional.empty()));

        assertEquals(destroyed + 1, ProjectConfig.DESTROYED.get());
        applicationContext.close();
    }

    public interface Rules {
        @ServiceCallBeforeInterceptor(AbstractInterceptor.class)
        void calculate();
    }

    public abstract static class AbstractInterceptor implements ServiceMethodBeforeAdvice {
    }

    @Configuration
    public static class ProjectConfig {
        static final AtomicInteger DESTROYED = new AtomicInteger();

        @Bean
        DisposableBean resource() {
            return DESTROYED::incrementAndGet;
        }
    }
}
