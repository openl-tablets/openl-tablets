package org.openl.rules.ruleservice.core;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.util.ClassUtils;

import org.openl.classloader.OpenLClassLoader;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.dependencies.ProjectExternalDependenciesHelper;
import org.openl.rules.project.instantiation.RulesInstantiationException;
import org.openl.rules.project.instantiation.RulesInstantiationStrategy;
import org.openl.rules.project.instantiation.SimpleMultiModuleInstantiationStrategy;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.ruleservice.core.interceptors.DynamicInterfaceAnnotationEnhancerHelper;
import org.openl.rules.ruleservice.core.interceptors.ServiceInvocationAdviceListener;
import org.openl.rules.ruleservice.loader.RuleServiceLoader;
import org.openl.rules.ruleservice.management.ServiceManagerImpl;
import org.openl.runtime.ASMProxyFactory;
import org.openl.types.IOpenClass;

/**
 * Default implementation of RuleServiceOpenLServiceInstantiationFactory. Depend on RuleLoader.
 *
 * @author Marat Kamalov
 */
@Slf4j
public class RuleServiceOpenLServiceInstantiationFactoryImpl implements RuleServiceInstantiationFactory {

    private static final String SPRING_CONFIG = "spring.SpringConfig";
    private static final String SPRING_CONFIG_PATH = ClassUtils.convertClassNameToResourcePath(SPRING_CONFIG);

    /**
     * The loader of the projects of a deployment, set right after the factory is built.
     */
    @Setter
    private @Nullable RuleServiceLoader ruleServiceLoader;

    @Setter
    private Map<String, Object> externalParameters = Map.of();

    /**
     * The dependency manager of each deployment. A service published only to Java is compiled on its first call, so
     * the services of a deployment may ask for it from several threads at once.
     */
    private final Map<DeploymentDescription, RuleServiceDependencyManager> dependencyManagerMap =
            new ConcurrentHashMap<>();

    @Getter
    @Setter
    private @Nullable ObjectProvider<Collection<ServiceInvocationAdviceListener>> serviceInvocationAdviceListeners;

    private final ServiceManagerImpl serviceManager;

    private final ApplicationContext applicationContext;

    // The service manager depends on this factory, so it is injected lazily to break the cycle.
    public RuleServiceOpenLServiceInstantiationFactoryImpl(@Lazy ServiceManagerImpl serviceManager,
                                                          ApplicationContext applicationContext) {
        this.serviceManager = serviceManager;
        this.applicationContext = applicationContext;
    }

    private void initService(ServiceDescription serviceDescription,
                             RuleServiceDependencyManager dependencyManager,
                             OpenLService service) throws RuleServiceInstantiationException, RulesInstantiationException {
        Objects.requireNonNull(serviceDescription, "serviceDescription cannot be null");
        Objects.requireNonNull(dependencyManager, "dependencyManager cannot be null");
        Collection<Module> modules = serviceDescription.getModules();

        var instantiationStrategy = new SimpleMultiModuleInstantiationStrategy(modules, dependencyManager, true);
        // The service description holds the deployment-wide default, overridden by the project's rules-deploy.xml.
        instantiationStrategy.setProvideRuntimeContext(serviceDescription.isProvideRuntimeContext());
        var parameters = ProjectExternalDependenciesHelper
                .buildExternalParamsWithProjectDependencies(externalParameters, serviceDescription.getProjectDescriptor());
        instantiationStrategy.setExternalParameters(parameters);
        compileOpenClass(service, instantiationStrategy);
        var serviceClassLoader = resolveServiceClassLoader(service, instantiationStrategy);
        var oldClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(serviceClassLoader);
            var serviceTarget = resolveInterfaceAndClassLoader(service,
                    serviceDescription,
                    instantiationStrategy);
            var configurationClass = isPublished(service)
                    ? findSpringConfig(dependencyManager, serviceDescription.getProjectDescriptor())
                    : null;
            instantiateServiceBean(service, serviceDescription, serviceTarget, serviceClassLoader, configurationClass);
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }

    /**
     * Returns the Spring configuration of the project deployed as the service, or {@code null} when it has none.
     *
     * <p>The configuration is the {@code spring.SpringConfig} class annotated with {@code @Configuration}, compiled or
     * as a Groovy script, on the classpath of the project itself. The configuration of a dependency project never
     * applies: only the project deployed as the service decides how the service is configured.
     *
     * <p>A {@code spring.SpringConfig} class without {@code @Configuration} is skipped. A project whose
     * {@code spring/SpringConfig} file defines no such class fails the service.
     */
    private static @Nullable Class<?> findSpringConfig(RuleServiceDependencyManager dependencyManager,
                                                       @Nullable ProjectDescriptor project)
            throws RuleServiceInstantiationException {
        if (project == null) {
            return null;
        }
        var projectClassLoader = dependencyManager.getExternalJarsClassLoader(project);
        var own = Stream.of(ClassUtils.CLASS_FILE_SUFFIX, ".groovy")
                .anyMatch(suffix -> projectClassLoader.findResource(SPRING_CONFIG_PATH + suffix) != null);
        if (!own) {
            return null;
        }
        try {
            var configurationClass = Class.forName(SPRING_CONFIG, false, projectClassLoader);
            return configurationClass.isAnnotationPresent(Configuration.class) ? configurationClass : null;
        } catch (ClassNotFoundException e) {
            throw new RuleServiceInstantiationException(
                    "Failed to load the Spring configuration '%s' of project '%s'.".formatted(SPRING_CONFIG,
                            project.getName()),
                    e);
        }
    }

    /**
     * Tells whether any publisher publishes the service. A service published nowhere, such as the one of a project
     * with empty {@code <publishers/>}, is only a dependency of other services: it gets no Spring configuration. Its
     * interceptors, if it has any, get the beans of OpenL Rule Services only, and an interceptor that needs a bean of
     * the configuration of the project fails the service.
     *
     * <p>Without the service manager, the service counts as published.
     */
    private boolean isPublished(OpenLService service) {
        return getServiceManagerIfAvailable()
                .map(manager -> manager.isPublished(service.getPublishers()))
                .orElse(true);
    }

    private ClassLoader resolveServiceClassLoader(OpenLService service,
                                                  RulesInstantiationStrategy instantiationStrategy) throws RulesInstantiationException,
            RuleServiceInstantiationException {
        var openClass = (XlsModuleOpenClass) Objects.requireNonNull(service.getOpenClass(),
                () -> "Service '%s' is not compiled".formatted(service.getDeployPath()));
        var moduleGeneratedClassesClassLoader = openClass.getClassGenerationClassLoader();
        var openLClassLoader = new OpenLClassLoader(null);
        openLClassLoader.addClassLoader(moduleGeneratedClassesClassLoader);
        openLClassLoader.addClassLoader(instantiationStrategy.getClassLoader());
        service.setClassLoader(openLClassLoader);
        return openLClassLoader;
    }

    private void compileOpenClass(OpenLService service,
                                  RulesInstantiationStrategy instantiationStrategy) throws RulesInstantiationException {
        var compiledOpenClass = instantiationStrategy.compile();
        service.setCompiledOpenClass(compiledOpenClass);
    }

    private void instantiateServiceBean(OpenLService service,
                                        ServiceDescription serviceDescription,
                                        Pair<Object, Map<Method, Method>> serviceTarget,
                                        ClassLoader classLoader,
                                        @Nullable Class<?> configurationClass)
            throws RuleServiceInstantiationException {
        Class<?> serviceClass = service.getServiceClass();
        try {
            if (!serviceClass.isInterface()) {
                // deprecated approach with wrapper: service class is not
                // interface
                throw new RuleServiceRuntimeException(
                        "Failed to create a proxy for service target object. Deprecated approach with wrapper: service class is not an interface.");
            }
            var serviceInvocationAdvice = new ServiceInvocationAdvice(service.getOpenClass(),
                    serviceTarget.getLeft(),
                    serviceTarget.getRight(),
                    classLoader,
                    configurationClass,
                    getListServiceInvocationAdviceListeners(),
                    applicationContext,
                    Optional.ofNullable(serviceDescription.getRulesDeploy()),
                    Optional.ofNullable(serviceDescription.getProjectDescriptor()));
            Object proxyServiceBean = ASMProxyFactory
                    .newProxyInstance(classLoader, serviceInvocationAdvice, serviceClass);
            service.setServiceBean(proxyServiceBean);
            service.setServiceContext(serviceInvocationAdvice.serviceContext);
        } catch (Exception t) {
            throw new RuleServiceRuntimeException("Failed to create a proxy for service target object.", t);
        }
    }

    private Optional<ServiceManagerImpl> getServiceManagerIfAvailable() {
        return Optional.ofNullable(serviceManager);
    }

    private Pair<Object, Map<Method, Method>> resolveInterfaceAndClassLoader(OpenLService service,
                                                                             ServiceDescription serviceDescription,
                                                                             RulesInstantiationStrategy instantiationStrategy) throws RuleServiceInstantiationException,
            RulesInstantiationException {
        var serviceClassName = service.getServiceClassName();
        Class<?> serviceClass;
        Class<?> serviceTargetClass;
        Object serviceTarget;
        var serviceClassLoader = service.getClassLoader();

        if (serviceClassName != null) {
            try {
                serviceClass = serviceClassLoader.loadClass(serviceClassName.trim());
                if (!serviceClass.isInterface()) {
                    throw new RuleServiceRuntimeException(
                            "Failed to apply service class '%s'. Interface is expected, but class is found.".formatted(
                                    serviceClass));
                }
                serviceTargetClass = RuleServiceInstantiationFactoryHelper
                        .buildInterfaceForInstantiationStrategy(serviceClass,
                                instantiationStrategy.getClassLoader(),
                                instantiationStrategy.instantiate(),
                                serviceDescription.isProvideRuntimeContext());
                instantiationStrategy.setServiceClass(serviceTargetClass);
                service.setServiceClass(serviceClass);
                serviceTarget = instantiationStrategy.instantiate();
            } catch (ClassNotFoundException | NoClassDefFoundError e) {
                throw new RuleServiceRuntimeException(
                        "Failed to load a service class '%s'.".formatted(serviceClassName),
                        e);
            }
        } else {
            log.info("Service class is undefined for service '{}'. Generated interface is used.", service.getDeployPath());
            serviceTargetClass = instantiationStrategy.getInstanceClass();
            serviceTarget = instantiationStrategy.instantiate();
            var openClass = service.getOpenClass();
            var annotatedClass = processAnnotatedTemplateClass(serviceDescription, serviceTargetClass, openClass, serviceClassLoader);
            serviceClass = RuleServiceInstantiationFactoryHelper.buildInterfaceForService(openClass,
                    annotatedClass,
                    serviceClassLoader,
                    serviceTarget,
                    serviceDescription.isProvideRuntimeContext());
            service.setServiceClass(serviceClass);
        }
        var methodMap = RuleServiceInstantiationFactoryHelper.getMethodMap(serviceClass, serviceTargetClass, serviceTarget, serviceClassLoader, service.getOpenClass());
        return Pair.of(serviceTarget, methodMap);
    }

    private Class<?> processAnnotatedTemplateClass(ServiceDescription serviceDescription,
                                                   Class<?> serviceClass,
                                                   IOpenClass openClass,
                                                   ClassLoader classLoader) {
        var annotationTemplateClassName = serviceDescription.getAnnotationTemplateClassName();
        if (annotationTemplateClassName != null) {
            try {
                var annotationTemplateClass = classLoader.loadClass(annotationTemplateClassName.trim());
                if (annotationTemplateClass.isInterface() || Modifier
                        .isAbstract(annotationTemplateClass.getModifiers())) {
                    var decoratedClass = DynamicInterfaceAnnotationEnhancerHelper
                            .decorate(serviceClass, annotationTemplateClass, openClass, classLoader);
                    log.info("Annotation template class '{}' is used for service {}.",
                            annotationTemplateClassName,
                            serviceDescription.getDeployPath());
                    return decoratedClass;
                }
                throw new RuleServiceRuntimeException("Failed to apply annotation template class '%s'. Interface or abstract class is expected, but class is found.".formatted(
                        annotationTemplateClassName));
            } catch (RuleServiceRuntimeException e) {
                throw e;
            } catch (Exception | NoClassDefFoundError e) {
                throw new RuleServiceRuntimeException(
                        "Failed to load or apply annotation template class '%s'.".formatted(
                                annotationTemplateClassName),
                        e);
            }
        }
        return serviceClass;
    }

    @Override
    public OpenLService createService(final ServiceDescription serviceDescription) {
        log.debug("Resolving modules for service '{}'.", serviceDescription.getDeployPath());
        Collection<Module> modules = serviceDescription.getModules();

        var builder = new OpenLService.OpenLServiceBuilder();
        builder.setName(serviceDescription.getName())
                .setUrl(serviceDescription.getUrl())
                .setDeployPath(serviceDescription.getDeployPath())
                .setServiceClassName(serviceDescription.getServiceClassName())
                .setProvideRuntimeContext(serviceDescription.isProvideRuntimeContext())
                .addModules(modules)
                .setDeployment(serviceDescription.getDeployment());

        for (String publisher : serviceDescription.getPublishers()) {
            builder.addPublisher(publisher);
        }

        return builder.build(new AbstractOpenLServiceInitializer() {
            @Override
            public void init(OpenLService openLService) throws RuleServiceInstantiationException {
                try {
                    initService(serviceDescription, getDependencyManager(serviceDescription), openLService);
                } catch (RuleServiceInstantiationException e) {
                    throw e;
                } catch (Exception e) {
                    throw new RuleServiceInstantiationException(
                            "Failed to initialize service '%s'.".formatted(openLService.getDeployPath()),
                            e);
                }
            }
        });
    }

    public Collection<ServiceInvocationAdviceListener> getListServiceInvocationAdviceListeners() {
        var provider = serviceInvocationAdviceListeners;
        var listeners = provider == null ? null : provider.getIfAvailable();
        return listeners == null ? List.of() : listeners;
    }

    @Override
    public void clean(ServiceDescription serviceDescription) {
        var dependencyManager = dependencyManagerMap.remove(serviceDescription.getDeployment());
        // None when no service of the deployment has been compiled
        if (dependencyManager != null) {
            dependencyManager.resetAll();
        }
    }

    private RuleServiceDependencyManager getDependencyManager(ServiceDescription serviceDescription) {
        return dependencyManagerMap.computeIfAbsent(serviceDescription.getDeployment(),
                deployment -> new RuleServiceDependencyManager(deployment,
                        Objects.requireNonNull(ruleServiceLoader, "ruleServiceLoader is not set"),
                        Thread.currentThread().getContextClassLoader(),
                        externalParameters));
    }

}
