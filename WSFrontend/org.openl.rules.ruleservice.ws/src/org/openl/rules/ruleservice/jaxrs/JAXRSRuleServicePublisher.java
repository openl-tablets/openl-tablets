package org.openl.rules.ruleservice.jaxrs;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import jakarta.ws.rs.ext.ExceptionMapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.jakarta.rs.json.JacksonJsonProvider;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.cxf.endpoint.Server;
import org.apache.cxf.feature.Feature;
import org.apache.cxf.jaxrs.lifecycle.SingletonResourceProvider;
import org.apache.cxf.jaxrs.spring.JAXRSServerFactoryBeanDefinitionParser;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;

import org.openl.rules.openapi.OpenApiReferenceGuard;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceDeployException;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;
import org.openl.rules.ruleservice.core.RuleServiceUndeployException;
import org.openl.rules.ruleservice.core.ServiceInvocationAdvice;
import org.openl.rules.ruleservice.publish.RuleServicePublisher;
import org.openl.rules.ruleservice.publish.URLHelper;
import org.openl.rules.ruleservice.storelogdata.CollectOperationResourceInfoInterceptor;
import org.openl.rules.ruleservice.storelogdata.CollectRequestMessageInInterceptor;
import org.openl.rules.ruleservice.storelogdata.CollectResponseMessageOutInterceptor;
import org.openl.rules.ruleservice.storelogdata.PopulateStoreLogDataInterceptor;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataManager;

/**
 * DeploymentAdmin to expose services via HTTP using JAXRS.
 *
 * @author Nail Samatov, Marat Kamalov
 */
@Slf4j
@RequiredArgsConstructor
public class JAXRSRuleServicePublisher implements RuleServicePublisher {
    private static final String REST_PREFIX = "REST/";

    private final Map<OpenLService, Server> runningServices = new ConcurrentHashMap<>();

    @Value("${ruleservice.authentication.enabled}")
    private final boolean authenticationEnabled;

    @Getter
    @Setter(onMethod_ = @Autowired)
    private StoreLogDataManager storeLogDataManager;

    private final List<ExceptionMapper> exceptionMappers;

    private final List<Feature> features;

    private final Environment environment;

    /** Tells the reader of the OpenAPI file of a project which remote hosts a {@code $ref} may lead to. */
    @Autowired
    void allowOpenApiReferenceHosts(@Value("${" + OpenApiReferenceGuard.ALLOWED_HOSTS_PROPERTY + ":}") String hosts) {
        OpenApiReferenceGuard.setAllowedHosts(hosts);
    }

    @Override
    public void deploy(final OpenLService service) throws RuleServiceDeployException {
        try {
            if (service.getServiceClass().getMethods().length == 0) {
                throw new IllegalArgumentException("The service has no public methods.");
            }
        } catch (Exception e) {
            throw new RuleServiceDeployException(e.getMessage(), e);
        }

        var oldClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(service.getClassLoader());
            var svrFactory = new JAXRSServerFactoryBeanDefinitionParser.SpringJAXRSServerFactoryBean();
            svrFactory.setApplicationContext(service.getServiceContext());
            var url = "/" + getUrl(service);
            svrFactory.setAddress(url);

            svrFactory.getFeatures().addAll(features);

            var serviceObjectMapper = service.getServiceContext().getBean(ServiceInvocationAdvice.OBJECT_MAPPER_ID, ObjectMapper.class);

            svrFactory.setProvider(new TextPlainMessageProvider(serviceObjectMapper));
            svrFactory.setProvider(new JacksonJsonProvider(serviceObjectMapper));

            if (getStoreLogDataManager().isEnabled()) {
                var storeLogDataInInterceptor = new CollectRequestMessageInInterceptor();
                svrFactory.getInInterceptors().add(storeLogDataInInterceptor);
                svrFactory.getInFaultInterceptors().add(storeLogDataInInterceptor);

                var storeLogDataOutInterceptor = new CollectResponseMessageOutInterceptor(getStoreLogDataManager());
                svrFactory.getOutInterceptors().add(storeLogDataOutInterceptor);
                svrFactory.getOutFaultInterceptors().add(storeLogDataOutInterceptor);

                var serviceInterceptor = new PopulateStoreLogDataInterceptor(service, serviceObjectMapper);
                svrFactory.getInInterceptors().add(serviceInterceptor);
                svrFactory.getInFaultInterceptors().add(serviceInterceptor);

                var operationResourceInfoInterceptor = new CollectOperationResourceInfoInterceptor();
                svrFactory.getInInterceptors().add(operationResourceInfoInterceptor);
                svrFactory.getInFaultInterceptors().add(operationResourceInfoInterceptor);
            }

            // Swagger support
            svrFactory.setProviders(exceptionMappers);

            var proxyServiceBean = new JAXRSOpenLServiceEnhancer().decorateServiceBean(service);
            // The first one is a decorated interface
            Class<?> serviceClass = proxyServiceBean.getClass().getInterfaces()[0];

            var openApiResource = new OpenApiResource(buildOpenApiProcessor(serviceClass, serviceObjectMapper, service));

            svrFactory.setResourceClasses(serviceClass, OpenApiResource.class);
            svrFactory.setResourceProvider(serviceClass, new SingletonResourceProvider(proxyServiceBean));
            svrFactory.setResourceProvider(OpenApiResource.class, new SingletonResourceProvider(openApiResource));

            var origClassLoader = svrFactory.getBus().getExtension(ClassLoader.class);
            try {
                svrFactory.getBus().setExtension(service.getClassLoader(), ClassLoader.class);
                var wsServer = svrFactory.create();
                runningServices.put(service, wsServer);
                log.info("Service '{}' has been exposed with URL '{}'.", service.getDeployPath(), url);
            } finally {
                svrFactory.getBus().setExtension(origClassLoader, ClassLoader.class);
            }
        } catch (Exception t) {
            throw new RuleServiceDeployException("Failed to deploy service '%s'.".formatted(service.getDeployPath()), t);
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }

    private Supplier<OpenAPI> buildOpenApiProcessor(Class<?> serviceClass,
                                                    ObjectMapper serviceObjectMapper,
                                                    OpenLService service) throws RuleServiceInstantiationException {
        var openApiMapper = Json.mapper().copy().setDefaultMergeable(true);
        var defaults = new DefaultOpenApiProcessor(openApiMapper, service.getName());
        UnaryOperator<OpenAPI> security = authenticationEnabled
                ? new SecurityOpenApiProcessor(openApiMapper)
                : UnaryOperator.identity();
        var custom = new CustomOpenApiProcessor(openApiMapper, service.getClassLoader(), environment);
        var finalizing = new FinalizingOpenApiProcessor(serviceClass, serviceObjectMapper);
        return () -> finalizing.apply(custom.apply(security.apply(defaults.get())));
    }

    @Override
    public @Nullable OpenLService getServiceByDeploy(String deployPath) {
        Objects.requireNonNull(deployPath, "deployPath cannot be null");
        for (OpenLService service : runningServices.keySet()) {
            if (Objects.equals(service.getDeployPath(), deployPath)) {
                return service;
            }
        }
        return null;
    }

    @Override
    public void undeploy(OpenLService service) throws RuleServiceUndeployException {
        Objects.requireNonNull(service, "service cannot be null");
        var server = runningServices.get(service);
        if (server == null) {
            throw new RuleServiceUndeployException(
                    "There is no running service with name '%s'.".formatted(service.getDeployPath()));
        }
        try {
            server.destroy();
            runningServices.remove(service);
            log.info("Service '{}' has been undeployed successfully.", service.getDeployPath());
        } catch (Exception t) {
            throw new RuleServiceUndeployException("Failed to undeploy service '%s'.".formatted(service.getDeployPath()),
                    t);
        }
    }

    @Override
    public String getUrl(OpenLService service) {
        String url = URLHelper.processURL(service.getUrl());
        var numOfServicesWithUrls = service.getPublishers().size();
        // Publishers are named in any case, as they are matched
        if (service.getPublishers().stream().anyMatch(RulesDeploy.PublisherType.KAFKA.name()::equalsIgnoreCase)) {
            numOfServicesWithUrls--;
        }
        if (numOfServicesWithUrls != 1) {
            url = REST_PREFIX + url;
        }
        return url;
    }

    @Override
    public String name() {
        return "RESTFUL";
    }
}
