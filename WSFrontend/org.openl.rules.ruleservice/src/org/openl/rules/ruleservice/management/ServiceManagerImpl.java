package org.openl.rules.ruleservice.management;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import jakarta.annotation.PreDestroy;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;

import org.openl.OpenClassUtil;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.message.Severity;
import org.openl.rules.ruleservice.conf.ServiceConfigurer;
import org.openl.rules.ruleservice.core.DeploymentDescription;
import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceDeployException;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationFactory;
import org.openl.rules.ruleservice.core.RuleServiceRedeployLock;
import org.openl.rules.ruleservice.core.RuleServiceUndeployException;
import org.openl.rules.ruleservice.core.ServiceDescription;
import org.openl.rules.ruleservice.loader.DataSourceListener;
import org.openl.rules.ruleservice.loader.DeploymentsUpdatedEvent;
import org.openl.rules.ruleservice.loader.RuleServiceLoader;
import org.openl.rules.ruleservice.publish.RuleServicePublisher;
import org.openl.rules.ruleservice.publish.RuleServicePublisherListener;
import org.openl.rules.ruleservice.servlet.ServiceInfo;
import org.openl.rules.ruleservice.servlet.ServiceInfoProvider;
import org.openl.util.CollectionUtils;
import org.openl.util.StringUtils;

/**
 * Handles data source modifications and controls all services.
 *
 * @author PUdalau
 */
@Slf4j
public class ServiceManagerImpl implements ServiceManager, DataSourceListener, ServiceInfoProvider, InitializingBean {
    private static final String UNDEPLOY_FAILED = "Failed to undeploy service '{}'.";

    @Setter
    private RuleServiceInstantiationFactory ruleServiceInstantiationFactory;
    @Setter
    private ServiceConfigurer serviceConfigurer;
    private RuleServiceLoader ruleServiceLoader;
    private final Map<String, Registration> services = new ConcurrentHashMap<>();
    private final Map<String, OpenLService> services2 = new ConcurrentHashMap<>();

    /**
     * A service description with the time it was deployed at, kept together so that a reader never sees one without
     * the other.
     */
    private record Registration(ServiceDescription description, Instant startedTime) {
    }

    @Setter(onMethod_ = @Autowired)
    private Collection<RuleServicePublisher> supportedPublishers;
    @Setter(onMethod_ = @Autowired(required = false))
    private Collection<RuleServicePublisherListener> listeners = List.of();

    @Getter
    private ServiceDescription serviceDescriptionInProcess;

    /**
     * Whether the services found at the start are deployed in the background, once the application is up, and not
     * while it starts.
     */
    @Setter
    private boolean deployInBackground;
    /** Set once the services found at the start are deployed, successfully or not. */
    private volatile boolean started;
    private boolean destroyed;
    private final AtomicBoolean backgroundDeploymentRequested = new AtomicBoolean();

    public void setRuleServiceLoader(RuleServiceLoader ruleServiceLoader) {
        if (this.ruleServiceLoader != null) {
            this.ruleServiceLoader.setListener(null);
        }
        this.ruleServiceLoader = ruleServiceLoader;
        if (this.ruleServiceLoader != null) {
            this.ruleServiceLoader.setListener(this);
        }
    }

    /**
     * Determine services to be deployed on start.
     */
    public void start() {
        if (deployInBackground) {
            log.info("The services are assembled in the background once the application is up.");
            return;
        }
        log.info("Assembling services after service manager start.");
        processServices();
        started = true;
    }

    /**
     * Deploys the services found at the start in a background thread, when the manager is set to do so.
     *
     * <p>The application is up by then, so the server answers the startup probe while the rules are compiled. The
     * readiness probe fails until the deployment ends: see {@link #isStarting()}. The deployment runs once, however
     * many contexts are refreshed.
     */
    @EventListener(ContextRefreshedEvent.class)
    public void onContextRefreshed() {
        if (deployInBackground && backgroundDeploymentRequested.compareAndSet(false, true)) {
            Thread.ofPlatform().name("deploy-services").daemon().start(this::startInBackground);
        }
    }

    private synchronized void startInBackground() {
        try {
            if (!destroyed) {
                log.info("Assembling services in the background after the application start.");
                processServices();
            }
        } finally {
            started = true;
        }
    }

    @Override
    @EventListener(DeploymentsUpdatedEvent.class)
    public void onDeploymentAdded() {
        log.info("Assembling services after data source modification.");
        processServices();
    }

    /**
     * Undeploys the services that are gone and deploys the new and the changed ones.
     *
     * <p>The service calls wait meanwhile, so no call runs on a service while it is undeployed.
     */
    private synchronized void processServices() {
        redeploy(gatherServicesToBeDeployed());
    }

    /**
     * Undeploys the services that are not given and deploys the given ones that are new or changed, while no service
     * call runs.
     */
    private synchronized void redeploy(Map<String, ServiceDescription> newServices) {
        var lock = RuleServiceRedeployLock.getInstance().getWriteLock();
        lock.lock();
        try {
            undeployUnnecessary(newServices);
            deployServices(newServices);
        } finally {
            lock.unlock();
        }
    }

    private Map<String, ServiceDescription> gatherServicesToBeDeployed() {
        try {
            var servicesToBeDeployed = serviceConfigurer
                    .getServicesToBeDeployed(ruleServiceLoader);
            var servicesByDeployPath = new HashMap<String, ServiceDescription>();
            for (ServiceDescription serviceDescription : servicesToBeDeployed) {
                servicesByDeployPath.put(serviceDescription.getDeployPath(), serviceDescription);
            }
            return servicesByDeployPath;
        } catch (Exception e) {
            log.error("Failed to gather services to be deployed.", e);
            return Map.of();
        }
    }

    private void undeployUnnecessary(Map<String, ServiceDescription> newServices) {
        for (String deployPath : services.keySet().toArray(StringUtils.EMPTY_STRING_ARRAY)) {
            if (!newServices.containsKey(deployPath)) {
                try {
                    undeploy(services.get(deployPath).description());
                } catch (Exception e) {
                    log.error(UNDEPLOY_FAILED, deployPath, e);
                }
            }
        }
    }

    private void deployServices(Map<String, ServiceDescription> newServices) {
        final var groupedServices = newServices.values()
                .stream()
                .collect(Collectors.groupingBy(ServiceDescription::getDeployment));
        for (List<ServiceDescription> serviceDescriptionsForDeployment : groupedServices.values()) {
            if (hasAtLeastOneToDeploy(serviceDescriptionsForDeployment)) {
                redeployServices(serviceDescriptionsForDeployment);
            }
        }
    }

    /**
     * Undeploys the running versions of the services, then deploys the services.
     */
    private void redeployServices(List<ServiceDescription> serviceDescriptionsForDeployment) {
        for (ServiceDescription serviceDescription : serviceDescriptionsForDeployment) {
            var old = services.get(serviceDescription.getDeployPath());
            if (old != null) {
                try {
                    undeploy(old.description());
                } catch (Exception e) {
                    log.error(UNDEPLOY_FAILED, serviceDescription.getDeployPath(), e);
                }
            }
        }
        for (ServiceDescription serviceDescription : serviceDescriptionsForDeployment) {
            try {
                deploy(serviceDescription);
            } catch (Exception | LinkageError e) {
                log.error("Failed to deploy service '{}'.", serviceDescription.getDeployPath(), e);
            }
        }
    }

    private boolean hasAtLeastOneToDeploy(List<ServiceDescription> serviceDescriptionsForCurrentDeployment) {
        for (ServiceDescription serviceDescription : serviceDescriptionsForCurrentDeployment) {
            var old = services.get(serviceDescription.getDeployPath());
            if (old != null) {
                var oldVersion = old.description().getDeployment().getVersion();
                if (oldVersion.compareTo(serviceDescription.getDeployment().getVersion()) != 0) {
                    return true;
                }
            } else {
                return true;
            }
        }
        return false;
    }

    private void undeploy(ServiceDescription serviceDescription) throws RuleServiceUndeployException {
        Objects.requireNonNull(serviceDescription, "service cannot be null");
        var serviceName = serviceDescription.getDeployPath();
        var service = getServiceByDeploy(serviceName);
        try {
            this.serviceDescriptionInProcess = serviceDescription;
            undeploy(serviceName);
            log.info("Service '{}' has been undeployed successfully.", serviceName);
        } finally {
            this.serviceDescriptionInProcess = null;
            services.remove(serviceName);
            releaseClassLoader(service);
            cleanDeploymentResources(serviceDescription);
        }
    }

    /**
     * Releases the class loader of a compiled service. A service that has never been compiled, such as one published to
     * Java only and never called, has none and is not compiled for it.
     */
    private static void releaseClassLoader(@Nullable OpenLService service) {
        if (service == null || service.getCompiledOpenClass() == null) {
            return;
        }
        try {
            OpenClassUtil.releaseClassLoader(service.getClassLoader());
        } catch (RuleServiceInstantiationException ignored) {
            // Best effort classloader cleanup
        }
    }

    private void cleanDeploymentResources(ServiceDescription serviceDescription) {
        var deployment = serviceDescription.getDeployment();
        if (services.values().stream().noneMatch(r -> r.description().getDeployment().equals(deployment))) {
            ruleServiceInstantiationFactory.clean(serviceDescription);
        }
    }

    private void deploy(ServiceDescription serviceDescription) throws RuleServiceDeployException {
        var servicePath = serviceDescription.getDeployPath();
        if (getServiceByDeploy(servicePath) != null) {
            throw new RuleServiceDeployException(
                    "The service with path '%s' is already deployed.".formatted(servicePath));
        }
        try {
            this.serviceDescriptionInProcess = serviceDescription;
            var newService = ruleServiceInstantiationFactory.createService(serviceDescription);
            deploy(newService);
            log.info("Service '{}' has been deployed successfully.", servicePath);
        } catch (RuleServiceInstantiationException e) {
            throw new RuleServiceDeployException("Failed on deploy a service.", e);
        } finally {
            this.serviceDescriptionInProcess = null;
            // Register a service even it was deployed unsuccessfully.
            services.put(servicePath, new Registration(serviceDescription, Instant.now()));
        }
    }

    // Null tells an unknown service, which the admin REST API answers with 404; empty is a service without errors.
    @SuppressWarnings("java:S1168")
    @Override
    public Collection<String> getServiceErrors(String deployPath) {
        var service = getServiceByDeploy(deployPath);
        if (service == null) {
            return null;
        }
        var openClass = service.getCompiledOpenClass();
        if (openClass != null) {
            Collection<OpenLMessage> messages = openClass.getAllMessages();
            var openLMessages = OpenLMessagesUtils.filterMessagesBySeverity(messages,
                    Severity.ERROR);
            var errors = openLMessages.stream().map(OpenLMessage::getSummary).toList();
            if (!errors.isEmpty()) {
                return errors;
            }

        }
        var exception = service.getException();
        return exception != null ? Set.of(exception.toString()) : List.of();
    }

    @Override
    public Manifest getManifest(String deployPath) {
        var registration = services.get(deployPath);
        if (registration == null) {
            return null;
        }
        return registration.description().getManifest();
    }

    @Override
    public Collection<ServiceInfo> getServicesInfo() {
        return services.values().stream().map(registration -> {
                    var s = registration.description();
                    var serviceByName = Optional.ofNullable(getServiceByDeploy(s.getDeployPath()));
                    return new ServiceInfo(registration.startedTime(),
                            s.getName(),
                            serviceByName.map(ServiceManagerImpl::hasError).orElse(true),
                            serviceByName.map(OpenLService::getUrls).orElseGet(Collections::emptyMap),
                            s.getDeployPath(),
                            s.getManifest() != null,
                            serviceByName.map(OpenLService::getDeployment).map(DeploymentDescription::getName).orElse(null));
                })
                .sorted(Comparator.comparing(ServiceInfo::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Override
    public boolean isReady() {
        return ruleServiceLoader.isReady();
    }

    @Override
    public boolean isStarting() {
        return !started;
    }

    private void setUrls(OpenLService service) {
        var result = new HashMap<String, String>();
        supportedPublishers.forEach(publisher -> {
            if (publisher.getServiceByDeploy(service.getDeployPath()) != null) {
                var url = publisher.getUrl(service);
                result.put(publisher.name(), url);
            }
        });
        service.setUrls(result);
    }

    private static boolean hasError(OpenLService service) {
        if (service.getCompiledOpenClass() == null && service.getException() == null) {
            // try to instantiate OpenL rules before checking error status
            try {
                service.getClassLoader();
            } catch (Exception e) {
                Throwable rootCause = ExceptionUtils.getRootCause(e);
                service.setException(rootCause);
            }
        }
        var compiledOpenClass = service.getCompiledOpenClass();
        return !(compiledOpenClass != null && service.getException() == null && !compiledOpenClass.hasErrors());
    }

    @Override
    public void deploy(OpenLService service) throws RuleServiceDeployException {
        Objects.requireNonNull(service, "service cannot be null");
        final var servicePath = service.getDeployPath();

        var publishers = resolvePublishers(service.getPublishers(),
                unknown -> log.warn(
                        "Publisher for '{}' is not registered. Please, check the configuration for service '{}'.",
                        unknown,
                        servicePath));
        Exception e1 = null;
        var deployedPublishers = new ArrayList<RuleServicePublisher>();
        if (!publishers.isEmpty()) {
            for (RuleServicePublisher publisher : publishers) {
                try {
                    publisher.deploy(service);
                    deployedPublishers.add(publisher);
                } catch (RuleServiceDeployException e) {
                    Throwable rootCause = ExceptionUtils.getRootCause(e);
                    service.setException(rootCause);
                    e1 = e;
                    break;
                }
            }
        } else {
            // if no publishers are found, service must be initialized anyway
            // otherwise, it may be failed on /readiness check if another deployment is in progress
            try {
                service.getClassLoader();
            } catch (Exception e) {
                e1 = e;
                Throwable rootCause = ExceptionUtils.getRootCause(e);
                service.setException(rootCause);
            }
        }
        services2.put(servicePath, service);
        if (e1 != null) {
            undeployFromPublishers(deployedPublishers, service, servicePath);
            throw new RuleServiceDeployException("Failed to deploy service.", e1);
        }
        setUrls(service);
        fireDeployListeners(service);
    }

    /**
     * Tells whether a service that declares the given publishers is published by any of them.
     *
     * <p>When OpenL Rule Services supports a single publisher, it publishes every service, whatever the service
     * declares. Otherwise, a service is published by the declared publishers that are supported.
     */
    public boolean isPublished(Collection<String> declaredPublishers) {
        return !resolvePublishers(declaredPublishers, unknown -> {}).isEmpty();
    }

    /**
     * Returns the supported publishers with the given names, or all supported publishers when only one is supported.
     * A name no supported publisher has is passed to the given consumer.
     */
    private List<RuleServicePublisher> resolvePublishers(Collection<String> sp, Consumer<String> unknownPublisher) {
        var publishers = new ArrayList<RuleServicePublisher>();
        if (supportedPublishers.size() > 1) {
            for (String p : sp) {
                supportedPublishers.stream()
                        .filter(n -> n.name().equalsIgnoreCase(p))
                        .findFirst()
                        .ifPresentOrElse(publishers::add, () -> unknownPublisher.accept(p));
            }
        } else {
            publishers.addAll(supportedPublishers);
        }
        return publishers;
    }

    private static void undeployFromPublishers(List<RuleServicePublisher> deployedPublishers,
                                               OpenLService service,
                                               String servicePath) {
        for (RuleServicePublisher publisher : deployedPublishers) {
            try {
                publisher.undeploy(service);
            } catch (RuleServiceUndeployException e) {
                log.error(UNDEPLOY_FAILED, servicePath, e);
            }
        }
    }

    private void fireDeployListeners(OpenLService service) {
        for (RuleServicePublisherListener listener : listeners) {
            listener.onDeploy(service);
        }
    }

    @Override
    public OpenLService getServiceByDeploy(String deployPath) {
        Objects.requireNonNull(deployPath, "servicePath cannot be null");
        return services2.get(deployPath);
    }

    @Override
    public Collection<OpenLService> getServices() {
        return Collections.unmodifiableCollection(services2.values());
    }

    @Override
    public Collection<OpenLService> getServicesByDeployment(String deploymentName) {
        return services2.values()
                .stream()
                .filter(service -> service.getDeployment().getName().equals(deploymentName))
                .toList();
    }

    @Override
    public void undeploy(String deployPath) throws RuleServiceUndeployException {
        Objects.requireNonNull(deployPath, "deployPath cannot be null");
        var undeployService = services2.get(deployPath);
        Objects.requireNonNull(undeployService, "Service '%s' has not been found.".formatted(deployPath));
        RuleServiceUndeployException e1 = null;
        for (RuleServicePublisher publisher : supportedPublishers) {
            if (publisher.getServiceByDeploy(deployPath) != null) {
                try {
                    publisher.undeploy(undeployService);
                } catch (RuleServiceUndeployException e) {
                    e1 = e;
                }
            }
        }
        if (e1 == null) {

            var serviceContext = undeployService.getServiceContext();
            if (serviceContext != null) {
                // Null is possible when deployment was unsuccessful
                serviceContext.close();
            }
            undeployService.setServiceContext(null);
            services2.remove(deployPath);
        } else {
            throw new RuleServiceUndeployException("Failed to undeploy a service.", e1);
        }
        fireUndeployListeners(deployPath);
    }

    private void fireUndeployListeners(String deployPath) {
        for (RuleServicePublisherListener listener : listeners) {
            listener.onUndeploy(deployPath);
        }
    }

    @Override
    public void afterPropertiesSet() {
        if (CollectionUtils.isEmpty(supportedPublishers)) {
            throw new BeanInitializationException("At least one supported publisher must be registered.");
        }
    }

    /**
     * Undeploys all services once the service calls in progress end, and not while the services are redeployed.
     */
    @PreDestroy
    public synchronized void destroy() {
        // a deployment in the background that has not begun yet deploys nothing afterwards
        destroyed = true;
        redeploy(Map.of());
    }
}
