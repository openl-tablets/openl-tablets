package org.openl.rules.ruleservice.management;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import org.openl.rules.common.impl.CommonVersionImpl;
import org.openl.rules.ruleservice.conf.ServiceConfigurer;
import org.openl.rules.ruleservice.core.DeploymentDescription;
import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.ResourceLoader;
import org.openl.rules.ruleservice.core.RuleServiceDeployException;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationFactory;
import org.openl.rules.ruleservice.core.RuleServiceRedeployLock;
import org.openl.rules.ruleservice.core.RuleServiceUndeployException;
import org.openl.rules.ruleservice.core.ServiceDescription;
import org.openl.rules.ruleservice.loader.RuleServiceLoader;
import org.openl.rules.ruleservice.publish.RuleServicePublisher;

class ServiceManagerImplTest {

    private static final String DEPLOY_PATH = "deployment/service";

    @Test
    void undeploysARemovedServiceWhileTheServiceCallsWait() throws Exception {
        var deployment = new DeploymentDescription("deployment", new CommonVersionImpl("1"));
        var description = new ServiceDescription.ServiceDescriptionBuilder().setName("service")
                .setServicePath(DEPLOY_PATH)
                .setDeployment(deployment)
                .setResourceLoader(mock(ResourceLoader.class))
                .setModules(List.of())
                .build();
        var configurer = mock(ServiceConfigurer.class);
        // Deployed first, then removed from the repository
        when(configurer.getServicesToBeDeployed(any())).thenReturn(List.of(description), List.of());
        var factory = mock(RuleServiceInstantiationFactory.class);
        when(factory.createService(description)).thenAnswer(i -> new OpenLService.OpenLServiceBuilder()
                .setName("service")
                .setDeployPath(DEPLOY_PATH)
                .setDeployment(deployment)
                .build(service -> {
                }));

        var published = new AtomicReference<OpenLService>();
        var callsRunDuringUndeployment = new AtomicBoolean();
        var publisher = mock(RuleServicePublisher.class);
        when(publisher.name()).thenReturn("RESTFUL");
        doAnswer(i -> {
            published.set(i.getArgument(0));
            return null;
        }).when(publisher).deploy(any());
        when(publisher.getServiceByDeploy(DEPLOY_PATH)).thenAnswer(i -> published.get());
        doAnswer(i -> {
            callsRunDuringUndeployment.set(canCallService());
            published.set(null);
            return null;
        }).when(publisher).undeploy(any());

        var manager = new ServiceManagerImpl();
        manager.setServiceConfigurer(configurer);
        manager.setRuleServiceInstantiationFactory(factory);
        manager.setSupportedPublishers(List.of(publisher));
        manager.setRuleServiceLoader(mock(RuleServiceLoader.class));

        manager.start();
        manager.onDeploymentAdded();

        verify(publisher).undeploy(any());
        assertFalse(callsRunDuringUndeployment.get());
    }

    @Test
    void undeploysAServiceNeverCompiledWithoutCompilingIt() throws Exception {
        var deployment = new DeploymentDescription("deployment", new CommonVersionImpl("1"));
        var description = new ServiceDescription.ServiceDescriptionBuilder().setName("service")
                .setServicePath(DEPLOY_PATH)
                .setDeployment(deployment)
                .setResourceLoader(mock(ResourceLoader.class))
                .setModules(List.of())
                .build();
        var configurer = mock(ServiceConfigurer.class);
        when(configurer.getServicesToBeDeployed(any())).thenReturn(List.of(description), List.of());
        var compilations = new AtomicInteger();
        var factory = mock(RuleServiceInstantiationFactory.class);
        when(factory.createService(description)).thenAnswer(i -> new OpenLService.OpenLServiceBuilder()
                .setName("service")
                .setDeployPath(DEPLOY_PATH)
                .setDeployment(deployment)
                .build(service -> compilations.incrementAndGet()));
        // A publisher that compiles a service on its first call only, as the Java one does
        var published = new AtomicReference<OpenLService>();
        var publisher = mock(RuleServicePublisher.class);
        when(publisher.name()).thenReturn("JAVA");
        doAnswer(i -> {
            published.set(i.getArgument(0));
            return null;
        }).when(publisher).deploy(any());
        when(publisher.getServiceByDeploy(DEPLOY_PATH)).thenAnswer(i -> published.get());

        var manager = new ServiceManagerImpl();
        manager.setServiceConfigurer(configurer);
        manager.setRuleServiceInstantiationFactory(factory);
        manager.setSupportedPublishers(List.of(publisher));
        manager.setRuleServiceLoader(mock(RuleServiceLoader.class));

        manager.start();
        manager.onDeploymentAdded();

        verify(publisher).undeploy(any());
        assertEquals(0, compilations.get());
    }

    @Test
    void describesTheServicesWhileTheyAreRedeployed() throws Exception {
        var deployment = new DeploymentDescription("deployment", new CommonVersionImpl("1"));
        var description = new ServiceDescription.ServiceDescriptionBuilder().setName("service")
                .setServicePath(DEPLOY_PATH)
                .setDeployment(deployment)
                .setResourceLoader(mock(ResourceLoader.class))
                .setModules(List.of())
                .build();
        var calls = new AtomicInteger();
        // Deployed and removed in turn
        ServiceConfigurer configurer = loader -> calls.incrementAndGet() % 2 == 1 ? List.of(description) : List.of();
        var factory = mock(RuleServiceInstantiationFactory.class);
        when(factory.createService(description)).thenAnswer(i -> new OpenLService.OpenLServiceBuilder()
                .setName("service")
                .setDeployPath(DEPLOY_PATH)
                .setDeployment(deployment)
                .build(service -> {
                }));
        var manager = new ServiceManagerImpl();
        manager.setServiceConfigurer(configurer);
        manager.setRuleServiceInstantiationFactory(factory);
        manager.setSupportedPublishers(List.of(new MapPublisher()));
        manager.setRuleServiceLoader(mock(RuleServiceLoader.class));

        var redeployments = CompletableFuture.runAsync(() -> {
            for (var i = 0; i < 20_000; i++) {
                manager.onDeploymentAdded();
            }
        });
        Throwable failure = null;
        while (failure == null && !redeployments.isDone()) {
            try {
                manager.getServicesInfo();
            } catch (RuntimeException e) {
                failure = e;
            }
        }
        redeployments.get();

        assertNull(failure);
    }

    @Test
    void undeploysTheServicesOnShutdownOnceTheCallsEnd() throws Exception {
        var deployment = new DeploymentDescription("deployment", new CommonVersionImpl("1"));
        var description = new ServiceDescription.ServiceDescriptionBuilder().setName("service")
                .setServicePath(DEPLOY_PATH)
                .setDeployment(deployment)
                .setResourceLoader(mock(ResourceLoader.class))
                .setModules(List.of())
                .build();
        var factory = mock(RuleServiceInstantiationFactory.class);
        when(factory.createService(description)).thenAnswer(i -> new OpenLService.OpenLServiceBuilder()
                .setName("service")
                .setDeployPath(DEPLOY_PATH)
                .setDeployment(deployment)
                .build(service -> {
                }));
        var publisher = new MapPublisher();
        var manager = new ServiceManagerImpl();
        manager.setServiceConfigurer(loader -> List.of(description));
        manager.setRuleServiceInstantiationFactory(factory);
        manager.setSupportedPublishers(List.of(publisher));
        manager.setRuleServiceLoader(mock(RuleServiceLoader.class));
        manager.start();

        var call = RuleServiceRedeployLock.getInstance().getReadLock();
        call.lock();
        CompletableFuture<Void> shutdown;
        try {
            shutdown = CompletableFuture.runAsync(manager::destroy);
            var running = shutdown;
            assertThrows(TimeoutException.class, () -> running.get(200, TimeUnit.MILLISECONDS));
        } finally {
            call.unlock();
        }
        shutdown.get();

        assertNull(publisher.getServiceByDeploy(DEPLOY_PATH));
    }

    /**
     * Publishes the services to a map, the way the publishers of OpenL Rule Services keep them.
     */
    private static final class MapPublisher implements RuleServicePublisher {
        private final Map<String, OpenLService> services = new ConcurrentHashMap<>();

        @Override
        public void deploy(OpenLService service) throws RuleServiceDeployException {
            services.put(service.getDeployPath(), service);
        }

        @Override
        public void undeploy(OpenLService service) throws RuleServiceUndeployException {
            services.remove(service.getDeployPath());
        }

        @Override
        public OpenLService getServiceByDeploy(String deployPath) {
            return services.get(deployPath);
        }

        @Override
        public String getUrl(OpenLService service) {
            return service.getDeployPath();
        }
    }

    /**
     * Tells whether a service call that starts now on another thread runs at once.
     */
    private static boolean canCallService() throws Exception {
        var readLock = RuleServiceRedeployLock.getInstance().getReadLock();
        return CompletableFuture.supplyAsync(() -> {
            if (readLock.tryLock()) {
                readLock.unlock();
                return true;
            }
            return false;
        }).get();
    }
}
