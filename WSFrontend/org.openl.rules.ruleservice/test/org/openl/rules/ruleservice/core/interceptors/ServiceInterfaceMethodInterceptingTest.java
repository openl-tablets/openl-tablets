package org.openl.rules.ruleservice.core.interceptors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.openl.exception.OpenLUserRuntimeException;
import org.openl.rules.common.CommonVersion;
import org.openl.rules.common.impl.CommonVersionImpl;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.context.RulesRuntimeContextFactory;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.Deployment;
import org.openl.rules.project.abstraction.IProject;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.ruleservice.core.DeploymentDescription;
import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationFactoryHelper;
import org.openl.rules.ruleservice.core.RuleServiceOpenLServiceInstantiationFactoryImpl;
import org.openl.rules.ruleservice.core.RuleServiceWrapperException;
import org.openl.rules.ruleservice.core.ServiceDescription;
import org.openl.rules.ruleservice.core.annotations.ExternalParam;
import org.openl.rules.ruleservice.core.annotations.ServiceExtraMethod;
import org.openl.rules.ruleservice.core.annotations.ServiceExtraMethodHandler;
import org.openl.rules.ruleservice.core.interceptors.annotations.ServiceCallAfterInterceptor;
import org.openl.rules.ruleservice.core.interceptors.annotations.ServiceCallAroundInterceptor;
import org.openl.rules.ruleservice.core.interceptors.annotations.ServiceCallBeforeInterceptor;
import org.openl.rules.ruleservice.loader.RuleServiceLoader;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMember;

@TestPropertySource(properties = {"some.prop = @Value"})
@SpringJUnitConfig(locations = {"classpath:openl-ruleservice-beans.xml"})
class ServiceInterfaceMethodInterceptingTest {

    private static final String ELUSIVE_CLASS_NAME = "org.openl.test.MustNotBeFoundInClassloader";

    public static class ResultConverter extends AbstractServiceMethodAfterReturningAdvice<Double> {
        @Override
        public Double afterReturning(Method method, Object result, Object... args) {
            return ((Integer) result).doubleValue();
        }
    }

    public static class ResultConverter1 extends AbstractServiceMethodAfterReturningAdvice<Double> {
        @Override
        public Double afterReturning(Method method, Object result, Object... args) {
            return ((Double) result).doubleValue();
        }
    }

    public static class AroundInterceptor implements ServiceMethodAroundAdvice<Integer> {
        @Override
        public Integer around(Method interfaceMethod, Method beanMethod, Object proxy, Object... args) {
            return -1;
        }

    }

    public static class ExtraMethodAroundInterceptor implements ServiceMethodAroundAdvice<Double> {
        @Override
        public Double around(Method interfaceMethod, Method beanMethod, Object proxy, Object... args) {
            return (double) ((String) args[0]).length();
        }
    }

    public static class BeforeConverterA implements ServiceMethodBeforeAdvice {

        @Override
        public void before(Method interfaceMethod, Object serviceTarget, Object... args) throws Throwable {
            args[1] = "A+" + vl2 + args[1];
        }

        @Value("${some.prop}")
        private String vl2;

        @PostConstruct
        public void init() {
            vl2 += "+@PostConstruct-";
        }
    }

    public static class BeforeConverterB implements ServiceMethodBeforeAdvice {

        @Override
        public void before(Method interfaceMethod, Object serviceTarget, Object... args) throws Throwable {
            args[1] = "B-" + args[1];
        }
    }

    public static class BeforeConverterC implements ServiceMethodBeforeAdvice {

        @Override
        public void before(Method interfaceMethod, Object serviceTarget, Object... args) throws Throwable {
            args[1] = "C-" + args[1];
        }
    }

    public static class BeforeConverterD implements ServiceMethodBeforeAdvice {

        @Override
        public void before(Method interfaceMethod, Object serviceTarget, Object... args) throws Throwable {
            args[1] = "D-" + args[1];
        }
    }

    public static class BeforeConverterE implements ServiceMethodBeforeAdvice {

        @Override
        public void before(Method interfaceMethod, Object serviceTarget, Object... args) throws Throwable {
            args[1] = "E-" + args[1];
        }
    }

    public static class AfterConverter1 extends AbstractServiceMethodAfterReturningAdvice<String> {

        @Override
        public String afterReturning(Method interfaceMethod, Object result, Object... args) throws Exception {
            return result + "-1";
        }
    }

    public static class AfterConverter2 extends AbstractServiceMethodAfterReturningAdvice<String> {

        @Override
        public String afterReturning(Method interfaceMethod, Object result, Object... args) throws Exception {
            return result + "-2";
        }
    }

    public static class AfterConverter3 extends AbstractServiceMethodAfterReturningAdvice<String> {

        @Override
        public String afterReturning(Method interfaceMethod, Object result, Object... args) throws Exception {
            return result + "-3+" + vl2;
        }

        @Value("${some.prop}")
        private String vl2;

        @PostConstruct
        public void init() {
            vl2 += "+@PostConstruct";
        }

    }

    public static class AfterConverter4 extends AbstractServiceMethodAfterReturningAdvice<String> {

        @Override
        public String afterReturning(Method interfaceMethod, Object result, Object... args) throws Exception {
            return result + "-4";
        }
    }

    public static class AfterConverter5 extends AbstractServiceMethodAfterReturningAdvice<String> {

        @Autowired
        IOpenMember openMethod;

        @Override
        public String afterReturning(Method interfaceMethod, Object result, Object... args) throws Exception {
            return result + "-5: " + openMethod.getName() + " - @" + openMethod.getClass().getSimpleName();
        }
    }


    public interface OverloadInterface {
        @ServiceCallAfterInterceptor(ResultConverter1.class)
        Double driverRiskScoreOverloadTest(IRulesRuntimeContext runtimeContext, String driverRisk);

        @ServiceCallAfterInterceptor(ResultConverter.class)
        @ServiceCallAroundInterceptor(AroundInterceptor.class)
        Double driverRiskScoreNoOverloadTest(IRulesRuntimeContext runtimeContext, String driverRisk);

        @ServiceExtraMethod(NonExistedMethodServiceExtraMethodHandler.class)
        Double nonExistedMethod(String driverRisk);

        @ServiceExtraMethod(NonExistedMethodServiceExtraMethodHandler.class)
        @ServiceCallAroundInterceptor(ExtraMethodAroundInterceptor.class)
        Double aroundExtraMethod(String driverRisk);

        @ServiceExtraMethod(LoadClassServiceExtraMethodHandler.class)
        Object loadClassMethod();

        @ServiceExtraMethod(InjectOpenLBeansExtraMethodHandler.class)
        String testSpring();

        @ServiceCallBeforeInterceptor(BeforeConverterA.class)
        @ServiceCallBeforeInterceptor({BeforeConverterB.class, BeforeConverterC.class})
        @ServiceCallBeforeInterceptor(BeforeConverterD.class)
        @ServiceCallAfterInterceptor(AfterConverter1.class)
        @ServiceCallAfterInterceptor({AfterConverter2.class, AfterConverter3.class})
        @ServiceCallAfterInterceptor(AfterConverter4.class)
        @ServiceCallBeforeInterceptor(BeforeConverterE.class)
        @ServiceCallAfterInterceptor(AfterConverter5.class)
        String convert(IRulesRuntimeContext runtimeContext, String text);
    }

    public abstract static class AOverload {
        @ServiceCallAfterInterceptor(ResultConverter1.class)
        public abstract Double driverRiskScoreOverloadTest(String driverRisk);

        @ServiceCallAfterInterceptor(ResultConverter.class)
        @ServiceCallAroundInterceptor(AroundInterceptor.class)
        abstract Double driverRiskScoreNoOverloadTest(String driverRisk);

        @ServiceExtraMethod(NonExistedMethodServiceExtraMethodHandler.class)
        public abstract Double nonExistedMethod(String driverRisk);

        @ServiceExtraMethod(LoadClassServiceExtraMethodHandler.class)
        public abstract Object loadClassMethod();
    }

    public static class Overload {
        @ServiceCallAfterInterceptor(ResultConverter1.class)
        public Double driverRiskScoreOverloadTest(IRulesRuntimeContext runtimeContext, String driverRisk) {
            return null;
        }

        @ServiceCallAfterInterceptor(ResultConverter.class)
        @ServiceCallAroundInterceptor(AroundInterceptor.class)
        public Double driverRiskScoreNoOverloadTest(IRulesRuntimeContext runtimeContext, String driverRisk) {
            return null;
        }

        @ServiceExtraMethod(NonExistedMethodServiceExtraMethodHandler.class)
        public Double nonExistedMethod(String driverRisk) {
            return null;
        }

        @ServiceExtraMethod(LoadClassServiceExtraMethodHandler.class)
        public Object loadClassMethod() {
            return null;
        }
    }

    public static class NonExistedMethodServiceExtraMethodHandler implements ServiceExtraMethodHandler<Double> {
        @Override
        public Double invoke(Method interfaceMethod, Object serviceBean, Object... args) {
            return 12345d;
        }
    }

    public static class RejectingBefore implements ServiceMethodBeforeAdvice {
        static final String MESSAGE = "Rejected before the call.";

        @Override
        public void before(Method interfaceMethod, Object proxy, Object... args) {
            throw new OpenLUserRuntimeException(MESSAGE);
        }
    }

    public static class FailingHandler implements ServiceExtraMethodHandler<Double> {
        static final String MESSAGE = "Failed in the call.";

        @Override
        public Double invoke(Method interfaceMethod, Object serviceBean, Object... args) {
            throw new OpenLUserRuntimeException(MESSAGE);
        }
    }

    public static class FailingAfter extends AbstractServiceMethodAfterReturningAdvice<Double> {
        static final String MESSAGE = "Failed after the call.";

        @Override
        public Double afterReturning(Method interfaceMethod, Object result, Object... args) {
            throw new OpenLUserRuntimeException(MESSAGE);
        }
    }

    public interface FailingCallInterface {
        @ServiceExtraMethod(NonExistedMethodServiceExtraMethodHandler.class)
        @ServiceCallBeforeInterceptor(RejectingBefore.class)
        @ServiceCallAfterInterceptor(ResultConverter.class)
        Double rejected(String driverRisk);

        @ServiceExtraMethod(NonExistedMethodServiceExtraMethodHandler.class)
        @ServiceCallBeforeInterceptor(RejectingBefore.class)
        @ServiceCallAroundInterceptor(ExtraMethodAroundInterceptor.class)
        Double rejectedAround(String driverRisk);

        @ServiceExtraMethod(NonExistedMethodServiceExtraMethodHandler.class)
        @ServiceCallAfterInterceptor({FailingAfter.class, ResultConverter.class})
        Double failedAfter(String driverRisk);

        @ServiceExtraMethod(FailingHandler.class)
        Double failedCall(String driverRisk);

        @ServiceCallBeforeInterceptor(RejectingBefore.class)
        Double driverRiskScoreOverloadTest(IRulesRuntimeContext runtimeContext,
                                           String driverRisk,
                                           @ExternalParam String note);
    }

    /**
     * Records what the listeners learn of a call: the step and the message of its exception. It fails on the first
     * event that starts with the given text, after recording it.
     */
    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    static class RecordingListener implements ServiceInvocationAdviceListener {
        final List<String> events = new ArrayList<>();
        List<@Nullable Object> argsAfterMethod = List.of();
        private final @Nullable String failOn;

        RecordingListener() {
            this(null);
        }

        private void recordEvent(String event) {
            events.add(event);
            if (failOn != null && event.startsWith(failOn)) {
                throw new IllegalStateException("The listener fails.");
            }
        }

        @Override
        public void beforeMethodInvocation(Method interfaceMethod,
                                           Object[] args,
                                           @Nullable Object result,
                                           @Nullable Exception ex,
                                           Instantiator postProcessAdvice) {
            recordEvent("before method: " + messageOf(ex));
        }

        @Override
        public void afterMethodInvocation(Method interfaceMethod,
                                          Object[] args,
                                          @Nullable Object result,
                                          @Nullable Exception ex,
                                          Instantiator postProcessAdvice) {
            argsAfterMethod = Arrays.asList(args);
            recordEvent("after method: " + messageOf(ex));
        }

        @Override
        public void beforeServiceMethodAdvice(ServiceMethodAdvice serviceMethodAdvice,
                                              Method interfaceMethod,
                                              Object[] args,
                                              @Nullable Object result,
                                              @Nullable Exception ex,
                                              Instantiator postProcessAdvice) {
            recordEvent("before " + serviceMethodAdvice.getClass().getSimpleName() + ": " + messageOf(ex));
        }

        @Override
        public void afterServiceMethodAdvice(ServiceMethodAdvice serviceMethodAdvice,
                                             Method interfaceMethod,
                                             Object[] args,
                                             @Nullable Object result,
                                             @Nullable Exception ex,
                                             Instantiator postProcessAdvice) {
            recordEvent("after " + serviceMethodAdvice.getClass().getSimpleName() + ": " + messageOf(ex));
        }

        private static @Nullable String messageOf(@Nullable Exception ex) {
            return ex == null ? null : ex.getMessage();
        }
    }

    public static class LoadClassServiceExtraMethodHandler implements ServiceExtraMethodHandler<Object> {
        @Override
        public Object invoke(Method interfaceMethod, Object serviceBean, Object... args) throws Exception {
            Class<?> myBeanClass = Thread.currentThread()
                    .getContextClassLoader()
                    .loadClass("org.openl.generated.beans.MyBean");
            return myBeanClass.getDeclaredConstructor().newInstance();
        }
    }

    public static class InjectOpenLBeansExtraMethodHandler implements ServiceExtraMethodHandler<Object> {

        @Resource
        ClassLoader classLoader;

        IOpenClass openClass;

        @Autowired(required = false)
        IOpenMember openMember;

        String prop;

        InjectOpenLBeansExtraMethodHandler(@Autowired IOpenClass openClass, @Value("${some.prop}") String prop) {
            this.prop = prop;
            this.openClass = openClass;

        }

        @Override
        public String invoke(Method interfaceMethod, Object serviceBean, Object... args) throws Exception {
            var myBeanClass = classLoader.loadClass("org.openl.generated.beans.MyBean").getSimpleName();
            return myBeanClass + "_" + prop + "_" + openClass + "_" + openMember;
        }
    }

    @Autowired
    private RuleServiceOpenLServiceInstantiationFactoryImpl instantiationFactory;

    private DeploymentDescription deploymentDescription;
    private List<Module> modules;

    private ServiceDescription.ServiceDescriptionBuilder serviceDescriptionBuilder() {
        return new ServiceDescription.ServiceDescriptionBuilder().setServiceClassName(OverloadInterface.class.getName())
                .setName("service")
                .setUrl("/")
                .setDeployment(deploymentDescription)
                .setModules(modules)
                .setProjectDescriptor(new ProjectDescriptor())
                .setServicePath("service")
                .setResourceLoader(location -> null);
    }

    @BeforeEach
    void before() throws Exception {
        CommonVersion version = new CommonVersionImpl("0.0.1");
        deploymentDescription = new DeploymentDescription("someDeploymentName", version);

        modules = new ArrayList<>();
        Module module = new Module();
        module.setName("Overload");
        modules.add(module);
        ProjectDescriptor projectDescriptor = new ProjectDescriptor();
        projectDescriptor.setName("service");
        projectDescriptor.setModules(modules);
        projectDescriptor
                .setProjectFolder(Path.of("./test-resources/ServiceInterfaceMethodInterceptingTest").toAbsolutePath());
        module.setProject(projectDescriptor);
        module.setRulesRootPath("Overload.xls");

        var ruleServiceLoader = mock(RuleServiceLoader.class);
        assertNotNull(instantiationFactory);
        instantiationFactory.setRuleServiceLoader(ruleServiceLoader);

        when(ruleServiceLoader.resolveProject(deploymentDescription.getName(),
                deploymentDescription.getVersion(),
                projectDescriptor.getName())).thenReturn(projectDescriptor);
        Deployment deployment = mock(Deployment.class);
        List<IProject> projects = new ArrayList<>();
        AProject project = mock(AProject.class);
        projects.add(project);
        when(project.getName()).thenReturn("service");
        when(deployment.getProjects()).thenReturn(projects);
        when(deployment.getDeploymentName()).thenReturn(deploymentDescription.getName());
        when(deployment.getCommonVersion()).thenReturn(deploymentDescription.getVersion());
        when(ruleServiceLoader.getDeployment(deploymentDescription.getName(),
                deploymentDescription.getVersion())).thenReturn(deployment);
        when(ruleServiceLoader
                .resolveProject(deploymentDescription.getName(), deploymentDescription.getVersion(), "service"))
                .thenReturn(projectDescriptor);
    }

    @Test
    void testResultConverterInterceptor() throws Exception {
        OpenLService service = instantiationFactory.createService(serviceDescriptionBuilder().build());
        assertInstanceOf(OverloadInterface.class, service.getServiceBean());
        OverloadInterface instance = (OverloadInterface) service.getServiceBean();
        IRulesRuntimeContext runtimeContext = RulesRuntimeContextFactory.buildRulesRuntimeContext();
        Calendar calendar = Calendar.getInstance();
        calendar.set(2009, Calendar.JUNE, 15);
        runtimeContext.setCurrentDate(calendar.getTime());
        assertEquals(100, instance.driverRiskScoreOverloadTest(runtimeContext, "High Risk Driver"), 0.1);
    }

    @Test
    void testInterceptors() throws Exception {
        OpenLService service = instantiationFactory.createService(serviceDescriptionBuilder().build());
        assertInstanceOf(OverloadInterface.class, service.getServiceBean());
        OverloadInterface instance = (OverloadInterface) service.getServiceBean();
        IRulesRuntimeContext runtimeContext = RulesRuntimeContextFactory.buildRulesRuntimeContext();
        assertEquals("E-D-C-B-A+@Value+@PostConstruct-INPUT_-1-2-3+@Value+@PostConstruct-4-5: convert - @SpreadsheetWrapper", instance.convert(runtimeContext, "INPUT"));
    }

    @Test
    void testSpringAnnotations() throws Exception {
        OpenLService service = instantiationFactory.createService(serviceDescriptionBuilder().build());
        assertInstanceOf(OverloadInterface.class, service.getServiceBean());
        OverloadInterface instance = (OverloadInterface) service.getServiceBean();
        assertEquals("MyBean_@Value_VirtualModule_null", instance.testSpring());
    }

    @Test
    void testResultConverterInterceptor2() throws Exception {
        OpenLService service = instantiationFactory
                .createService(serviceDescriptionBuilder().setAnnotationTemplateClassName(AOverload.class.getName())
                        .setServiceClassName(null)
                        .build());
        Object serviceBean = service.getServiceBean();
        Method method = serviceBean.getClass()
                .getDeclaredMethod("driverRiskScoreOverloadTest", String.class);
        assertEquals(100, (Double) method.invoke(serviceBean, "High Risk Driver"), 0.1);
    }

    @Test
    void testNonExistedInRulesMethod() throws Exception {
        OpenLService service = instantiationFactory.createService(serviceDescriptionBuilder().build());
        assertInstanceOf(OverloadInterface.class, service.getServiceBean());
        OverloadInterface instance = (OverloadInterface) service.getServiceBean();
        IRulesRuntimeContext runtimeContext = RulesRuntimeContextFactory.buildRulesRuntimeContext();
        Calendar calendar = Calendar.getInstance();
        calendar.set(2009, Calendar.JUNE, 15);
        runtimeContext.setCurrentDate(calendar.getTime());
        assertEquals(12345, instance.nonExistedMethod("High Risk Driver"), 0.1);
    }

    @Test
    void testInterceptorClassloader() throws Exception {
        OpenLService service = instantiationFactory.createService(serviceDescriptionBuilder().build());
        assertInstanceOf(OverloadInterface.class, service.getServiceBean());
        OverloadInterface instance = (OverloadInterface) service.getServiceBean();
        IRulesRuntimeContext runtimeContext = RulesRuntimeContextFactory.buildRulesRuntimeContext();
        Calendar calendar = Calendar.getInstance();
        calendar.set(2009, Calendar.JUNE, 15);
        runtimeContext.setCurrentDate(calendar.getTime());
        assertNotNull(instance.loadClassMethod());
        assertEquals("org.openl.generated.beans.MyBean", instance.loadClassMethod().getClass().getName());
    }

    @Test
    void aroundInterceptorOfExtraMethodGetsArgumentsAsCalled() throws Exception {
        OpenLService service = instantiationFactory.createService(serviceDescriptionBuilder().build());
        OverloadInterface instance = (OverloadInterface) service.getServiceBean();

        assertEquals(16, instance.aroundExtraMethod("High Risk Driver"), 0.1);
    }

    @Test
    void listenersAfterRejectedRuleGetItsArgumentsWithoutExternalOnes() throws Exception {
        var listener = new RecordingListener();
        var context = RulesRuntimeContextFactory.buildRulesRuntimeContext();

        callFailing((instance, risk) -> instance.driverRiskScoreOverloadTest(context, risk, "a note"),
                RejectingBefore.MESSAGE,
                listener);

        assertEquals(List.of(context, "High Risk Driver"), listener.argsAfterMethod);
    }

    @Test
    void listenersOfMethodLearnTheRejectionOfBeforeInterceptor() throws Exception {
        var events = callFailing(FailingCallInterface::rejected, RejectingBefore.MESSAGE, new RecordingListener());

        assertEquals(List.of("before RejectingBefore: null",
                "after RejectingBefore: " + RejectingBefore.MESSAGE,
                "before method: " + RejectingBefore.MESSAGE,
                "after method: " + RejectingBefore.MESSAGE), events);
    }

    @Test
    void listenersOfAroundInterceptorLearnTheRejectionOfBeforeInterceptor() throws Exception {
        var events = callFailing(FailingCallInterface::rejectedAround,
                RejectingBefore.MESSAGE,
                new RecordingListener());

        assertEquals(List.of("before RejectingBefore: null",
                "after RejectingBefore: " + RejectingBefore.MESSAGE,
                "before ExtraMethodAroundInterceptor: " + RejectingBefore.MESSAGE,
                "after ExtraMethodAroundInterceptor: " + RejectingBefore.MESSAGE), events);
    }

    @Test
    void listenersOfAfterInterceptorLearnItsFailure() throws Exception {
        var events = callFailing(FailingCallInterface::failedAfter, FailingAfter.MESSAGE, new RecordingListener());

        assertEquals(List.of("before method: null",
                "after method: null",
                "before FailingAfter: null",
                "after FailingAfter: " + FailingAfter.MESSAGE), events);
    }

    @Test
    void failedListenerKeepsTheRejectionOfBeforeInterceptor() throws Exception {
        var events = callFailing(FailingCallInterface::rejected,
                RejectingBefore.MESSAGE,
                new RecordingListener("after method"));

        assertEquals("after method: " + RejectingBefore.MESSAGE, events.getLast());
    }

    @Test
    void failedListenerKeepsTheFailureOfInterceptor() throws Exception {
        var rejected = callFailing(FailingCallInterface::rejected,
                RejectingBefore.MESSAGE,
                new RecordingListener("after RejectingBefore"));
        var failedAfter = callFailing(FailingCallInterface::failedAfter,
                FailingAfter.MESSAGE,
                new RecordingListener("after FailingAfter"));

        assertEquals(List.of("before RejectingBefore: null",
                "after RejectingBefore: " + RejectingBefore.MESSAGE,
                "before method: " + RejectingBefore.MESSAGE,
                "after method: " + RejectingBefore.MESSAGE), rejected);
        assertEquals("after FailingAfter: " + FailingAfter.MESSAGE, failedAfter.getLast());
    }

    @Test
    void failedListenerKeepsTheFailureOfMethodAndTheNextListeners() throws Exception {
        var next = new RecordingListener();
        callFailing(FailingCallInterface::failedCall,
                FailingHandler.MESSAGE,
                new RecordingListener("after method"),
                next);

        assertEquals(List.of("before method: null", "after method: " + FailingHandler.MESSAGE), next.events);
    }

    @Test
    void failedListenerBeforeRejectedMethodKeepsTheListenersAfterIt() throws Exception {
        var events = callFailing(FailingCallInterface::rejected,
                RejectingBefore.MESSAGE,
                new RecordingListener("before method"));

        assertEquals("after method: " + RejectingBefore.MESSAGE, events.getLast());
    }

    /**
     * Calls a method of {@link FailingCallInterface} with the given listeners, checks that the call fails with the
     * given message, and returns what the first listener learnt of it.
     */
    private List<String> callFailing(BiFunction<FailingCallInterface, String, Double> call,
                                     String message,
                                     RecordingListener listener,
                                     RecordingListener... others) throws Exception {
        var previous = instantiationFactory.getServiceInvocationAdviceListeners();
        ObjectProvider<Collection<ServiceInvocationAdviceListener>> listeners = mock();
        var all = new ArrayList<ServiceInvocationAdviceListener>(List.of(listener));
        all.addAll(List.of(others));
        when(listeners.getIfAvailable()).thenReturn(all);
        instantiationFactory.setServiceInvocationAdviceListeners(listeners);
        try {
            var service = instantiationFactory.createService(
                    serviceDescriptionBuilder().setServiceClassName(FailingCallInterface.class.getName()).build());
            var instance = (FailingCallInterface) service.getServiceBean();

            var error = assertThrows(RuleServiceWrapperException.class, () -> call.apply(instance, "High Risk Driver"));
            assertEquals(message, error.getMessage());
            return listener.events;
        } finally {
            instantiationFactory.setServiceInvocationAdviceListeners(previous);
        }
    }

    @Test
    void testGroupAndAroundInterceptor2() throws Exception {
        OpenLService service = instantiationFactory.createService(serviceDescriptionBuilder().build());
        assertInstanceOf(OverloadInterface.class, service.getServiceBean());
        OverloadInterface instance = (OverloadInterface) service.getServiceBean();
        IRulesRuntimeContext runtimeContext = RulesRuntimeContextFactory.buildRulesRuntimeContext();
        Calendar calendar = Calendar.getInstance();
        calendar.set(2009, Calendar.JUNE, 15);
        runtimeContext.setCurrentDate(calendar.getTime());
        Double result = instance.driverRiskScoreNoOverloadTest(runtimeContext, "High Risk Driver");
        assertEquals(-1d, result, 0.1d);
    }

    @Test
    void testServiceClassUndecorating() throws Exception {
        ServiceDescription serviceDescription = serviceDescriptionBuilder().build();
        Class<?> interfaceForInstantiationStrategy = RuleServiceInstantiationFactoryHelper
                .buildInterfaceForInstantiationStrategy(OverloadInterface.class,
                        Thread.currentThread().getContextClassLoader(),
                        null,
                        serviceDescription.isProvideRuntimeContext());
        assertEquals(3, interfaceForInstantiationStrategy.getMethods().length);
        assertEquals(String.class, interfaceForInstantiationStrategy.getMethod("convert", IRulesRuntimeContext.class, String.class).getReturnType());
        assertEquals(Object.class, interfaceForInstantiationStrategy.getMethod("driverRiskScoreOverloadTest", IRulesRuntimeContext.class, String.class).getReturnType());
        assertEquals(Object.class, interfaceForInstantiationStrategy.getMethod("driverRiskScoreNoOverloadTest", IRulesRuntimeContext.class, String.class).getReturnType());
    }

    @Test
    void testMissingInterfaceClasses() {
        OpenLService service = instantiationFactory
                .createService(serviceDescriptionBuilder().setServiceClassName(ELUSIVE_CLASS_NAME).build());
        var e = assertThrows(RuleServiceInstantiationException.class, service::getServiceClass);
        Throwable actual = findExceptionByMessage(e,
                "Failed to load a service class 'org.openl.test.MustNotBeFoundInClassloader'.");
        assertNotNull(actual, "Exception must be present");
        assertInstanceOf(ClassNotFoundException.class, actual.getCause());

        service = instantiationFactory
                .createService(serviceDescriptionBuilder().setServiceClassName(null)
                        .setAnnotationTemplateClassName(ELUSIVE_CLASS_NAME)
                        .build());
        e = assertThrows(RuleServiceInstantiationException.class, service::getServiceClass);
        actual = findExceptionByMessage(e,
                "Failed to load or apply annotation template class 'org.openl.test.MustNotBeFoundInClassloader'.");
        assertNotNull(actual, "Exception must be present");
        assertInstanceOf(ClassNotFoundException.class, actual.getCause());

        service = instantiationFactory
                .createService(serviceDescriptionBuilder().setServiceClassName(null)
                        .setAnnotationTemplateClassName(Overload.class.getName())
                        .build());
        e = assertThrows(RuleServiceInstantiationException.class, service::getServiceClass);
        actual = findExceptionByMessage(e,
                "Failed to apply annotation template class 'org.openl.rules.ruleservice.core.interceptors.ServiceInterfaceMethodInterceptingTest$Overload'. Interface or abstract class is expected, but class is found.");
        assertNotNull(actual, "Exception must be present");

        service = instantiationFactory
                .createService(serviceDescriptionBuilder().setServiceClassName(AOverload.class.getName()).build());
        e = assertThrows(RuleServiceInstantiationException.class, service::getServiceClass);
        actual = findExceptionByMessage(e,
                "Failed to apply service class 'class org.openl.rules.ruleservice.core.interceptors.ServiceInterfaceMethodInterceptingTest$AOverload'. Interface is expected, but class is found.");
        assertNotNull(actual, "Exception must be present");
    }

    private static Throwable findExceptionByMessage(Exception e, String expectedMessage) {
        Throwable it = e;
        while (it != null && !Objects.equals(expectedMessage, it.getMessage())) {
            it = it.getCause();
        }
        return it;
    }

}
