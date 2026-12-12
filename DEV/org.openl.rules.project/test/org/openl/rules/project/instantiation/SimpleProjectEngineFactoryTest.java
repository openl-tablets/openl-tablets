package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.context.RulesRuntimeContextFactory;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.resolving.ProjectResolvingException;

class SimpleProjectEngineFactoryTest {

    @Test
    void failureWorkspaceTest() {
        var workspace = "test-resources/test1/third/third_rules/Third_Hello.xls";
        var builder = new SimpleProjectEngineFactoryBuilder<>().setProject("test-resources/test1/third")
                .setWorkspace(workspace);
        var error = assertThrows(IllegalArgumentException.class, builder::build);
        assertEquals("Workspace is not a directory with projects: " + workspace, error.getMessage());
    }

    @Test
    void failureProjectArgumentTest() {
        var builder = new SimpleProjectEngineFactoryBuilder<>();
        assertThrows(IllegalArgumentException.class, () -> builder.setProject(null));
    }

    @Test
    void failureProjectTest() {
        assertThrows(ProjectResolvingException.class, () -> {
            SimpleProjectEngineFactory<Object> simpleProjectEngineFactory = new SimpleProjectEngineFactoryBuilder<>()
                    .setProject("test-resources/project-engine")
                    .setWorkspace("test-resources/test1")
                    .build();
            simpleProjectEngineFactory.newInstance();
        });
    }

    @Test
    void dynamicInterfaceTest() throws Exception {
        SimpleProjectEngineFactory<Object> simpleProjectEngineFactory = new SimpleProjectEngineFactoryBuilder<>()
                .setProject("test-resources/test1/third")
                .setWorkspace("test-resources/test1")
                .build();
        var instance = simpleProjectEngineFactory.newInstance();
        assertNotNull(instance);
        assertNotNull(simpleProjectEngineFactory.getInterfaceClass());
        var sayHelloMethod = simpleProjectEngineFactory.getInterfaceClass().getMethod("sayHello");
        assertNotNull(sayHelloMethod);
    }

    public interface SayHello {
        String sayHello();
    }

    @Test
    void staticInterfaceTest() throws Exception {
        SimpleProjectEngineFactory<SayHello> simpleProjectEngineFactory = new SimpleProjectEngineFactoryBuilder<SayHello>()
                .setProject("test-resources/test1/third")
                .setWorkspace("test-resources/test1")
                .setInterfaceClass(SayHello.class)
                .build();
        var instance = simpleProjectEngineFactory.newInstance();
        assertNotNull(instance);
        assertNotNull(simpleProjectEngineFactory.getInterfaceClass());
        assertEquals(SayHello.class, simpleProjectEngineFactory.getInterfaceClass());
        assertInstanceOf(SayHello.class, instance);
    }

    @Test
    void dynamicInterfaceTest2() throws Exception {
        SimpleProjectEngineFactory<Object> simpleProjectEngineFactory = new SimpleProjectEngineFactoryBuilder<>()
                .setProject("test-resources/test1/third")
                .setProjectDependencies("test-resources/test1/first", "test-resources/test1/second")
                .build();
        var instance = simpleProjectEngineFactory.newInstance();
        assertNotNull(instance);
        assertNotNull(simpleProjectEngineFactory.getInterfaceClass());
        var sayHelloMethod = simpleProjectEngineFactory.getInterfaceClass().getMethod("sayHello");
        assertNotNull(sayHelloMethod);
    }

    @Test
    void cyclicProjectDependencies(@TempDir Path workspace) throws Exception {
        var root = writeProject(workspace, "root", "a");
        var a = writeProject(workspace, "a", "b");
        var b = writeProject(workspace, "b", "a");
        var factory = new SimpleProjectEngineFactoryBuilder<>().setProject(root)
                .setProjectDependencies(a, b)
                .build();

        var projects = factory.buildProjectDescriptors().stream().map(ProjectDescriptor::getName).toList();

        assertEquals(Set.of("root", "a", "b"), Set.copyOf(projects));
        assertEquals(3, projects.size());
    }

    private static String writeProject(Path workspace, String name, String dependency) throws IOException {
        var folder = Files.createDirectory(workspace.resolve(name));
        Files.writeString(folder.resolve("rules.xml"), """
                <project>
                    <name>%s</name>
                    <dependencies>
                        <dependency>
                            <name>%s</name>
                        </dependency>
                    </dependencies>
                </project>
                """.formatted(name, dependency));
        return folder.toString();
    }

    @Test
    void wrongProjectDependency() {
        SimpleProjectEngineFactory<Object> simpleProjectEngineFactory = new SimpleProjectEngineFactoryBuilder<>()
                .setProject("test-resources/test1/third")
                .setProjectDependencies("test-resources/test1")
                .build();
        assertThrows(OpenlNotCheckedException.class, simpleProjectEngineFactory::newInstance);
    }

    @Test
    void wrongProjectDependency2() {
        var builder = new SimpleProjectEngineFactoryBuilder<>()
                .setProject("test-resources/test1/third")
                .setProjectDependencies("test-resources/test1/unknown");
        assertThrows(IllegalArgumentException.class, builder::build);
    }

    @Test
    void invokeSimpleTest() throws Exception {
        SimpleProjectEngineFactory<Object> simpleProjectEngineFactory = new SimpleProjectEngineFactoryBuilder<>()
                .setProject("test-resources/multi-module-support/test2/project2")
                .setWorkspace("test-resources/multi-module-support/test2")
                .build();
        var instance = simpleProjectEngineFactory.newInstance();
        assertNotNull(instance);
        var interfaceClass = simpleProjectEngineFactory.getInterfaceClass();
        assertNotNull(interfaceClass);
        assertInstanceOf(interfaceClass, instance);
        assertEquals("Good Morning, World!", interfaceClass.getMethod("helloWorld", int.class).invoke(instance, 10));
        assertEquals(2, ((Object[]) interfaceClass.getMethod("getData1").invoke(instance)).length);
    }

    @Test
    void invokeEmptyContextTest() throws Exception {
        SimpleProjectEngineFactory<Object> simpleProjectEngineFactory = new SimpleProjectEngineFactoryBuilder<>()
                .setProject("test-resources/multi-module-support/test2/project3")
                .setWorkspace("test-resources/multi-module-support/test2")
                .build();
        var instance = simpleProjectEngineFactory.newInstance();
        assertNotNull(instance);
        var interfaceClass = simpleProjectEngineFactory.getInterfaceClass();
        assertNotNull(interfaceClass);
        assertInstanceOf(interfaceClass, instance);
        assertEquals("World, Good Morning!", interfaceClass.getMethod("worldHello", IRulesRuntimeContext.class, int.class).invoke(instance, null, 10));
        assertEquals(3, ((Object[]) interfaceClass.getMethod("getData2", IRulesRuntimeContext.class).invoke(instance, new DefaultRulesRuntimeContext())).length);
    }

    @Test
    void invokeContextTest() throws Exception {
        SimpleProjectEngineFactory<Object> simpleProjectEngineFactory = new SimpleProjectEngineFactoryBuilder<>()
                .setProject("test-resources/multi-module-support/test3/project2")
                .setWorkspace("test-resources/multi-module-support/test3")
                .build();
        var instance = simpleProjectEngineFactory.newInstance();
        assertNotNull(instance);
        Class<?> serviceClass = instance.getClass();

        IRulesRuntimeContext context = RulesRuntimeContextFactory.buildRulesRuntimeContext();
        context.setLob("lob2");

        var method = serviceClass.getMethod("hello", IRulesRuntimeContext.class, int.class);
        var result = method.invoke(instance, context, 10);
        assertEquals("Good Morning, World!", result);

        method = serviceClass.getMethod("getData1", IRulesRuntimeContext.class);
        result = method.invoke(instance, context);
        assertEquals(2, ((Object[]) result).length);

        method = serviceClass.getMethod("getData2", IRulesRuntimeContext.class);
        result = method.invoke(instance, context);
        assertEquals(3, ((Object[]) result).length);

        context.setLob("lob3");

        method = serviceClass.getMethod("hello", IRulesRuntimeContext.class, int.class);
        result = method.invoke(instance, context, 10);
        assertEquals("World, Good Morning!", result);

        method = serviceClass.getMethod("getData1", IRulesRuntimeContext.class);
        result = method.invoke(instance, context);
        assertEquals(2, ((Object[]) result).length);

        method = serviceClass.getMethod("getData2", IRulesRuntimeContext.class);
        result = method.invoke(instance, context);
        assertEquals(3, ((Object[]) result).length);

        context.setLob("lob1");

        method = serviceClass.getMethod("hello", IRulesRuntimeContext.class, int.class);
        result = method.invoke(instance, context, 10);
        assertEquals("Good Morning", result);

        method = serviceClass.getMethod("getData1", IRulesRuntimeContext.class);
        result = method.invoke(instance, context);
        assertEquals(2, ((Object[]) result).length);

        method = serviceClass.getMethod("getData2", IRulesRuntimeContext.class);
        result = method.invoke(instance, context);
        assertEquals(3, ((Object[]) result).length);
    }

}
