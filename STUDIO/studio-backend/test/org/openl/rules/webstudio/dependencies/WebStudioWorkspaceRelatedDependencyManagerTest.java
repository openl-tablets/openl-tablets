package org.openl.rules.webstudio.dependencies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.poi.util.LocaleUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.dependency.CompiledDependency;
import org.openl.dependency.DependencyType;
import org.openl.dependency.IDependencyManager;
import org.openl.dependency.ResolvedDependency;
import org.openl.exception.OpenLCompilationException;
import org.openl.rules.project.instantiation.AbstractDependencyManager;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.resolving.ProjectResolvingException;
import org.openl.syntax.code.Dependency;
import org.openl.syntax.impl.IdentifierNode;

class WebStudioWorkspaceRelatedDependencyManagerTest {

    public static class WebStudioWorkspaceRelatedSimpleProjectEngineFactoryBuilder<T> extends SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<T> {
        @Override
        public WebStudioWorkspaceRelatedSimpleProjectEngineFactory<T> build() {
            if (project == null || project.isEmpty()) {
                throw new IllegalArgumentException("project cannot be null or empty");
            }
            var projectFile = Path.of(project);
            var dependencies = getProjectDependencies();
            return new WebStudioWorkspaceRelatedSimpleProjectEngineFactory<>(projectFile,
                    dependencies,
                    classLoader,
                    interfaceClass,
                    externalParameters,
                    executionMode);
        }
    }

    public static class WebStudioWorkspaceRelatedSimpleProjectEngineFactory<T> extends SimpleProjectEngineFactory<T> {
        public WebStudioWorkspaceRelatedSimpleProjectEngineFactory(Path project,
                                                                   List<Path> projectDependencies,
                                                                   ClassLoader classLoader,
                                                                   Class<T> interfaceClass,
                                                                   Map<String, Object> externalParameters,
                                                                   boolean executionMode) {
            super(project,
                    projectDependencies,
                    classLoader,
                    interfaceClass,
                    externalParameters,
                    executionMode);
        }

        @Override
        protected IDependencyManager buildDependencyManager() throws ProjectResolvingException {
            return new WebStudioWorkspaceRelatedDependencyManager(buildProjectDescriptors(),
                    classLoader,
                    isExecutionMode(),
                    externalParameters,
                    true,
                    null,
                    project -> null);

        }
    }

    @Test
    void aBackgroundLoadLeavesNothingPoiCachedOnItsThread() throws Exception {
        var factory = (WebStudioWorkspaceRelatedSimpleProjectEngineFactory<?>)
                new WebStudioWorkspaceRelatedSimpleProjectEngineFactoryBuilder<>()
                        .setProject("test/rules/compilation")
                        .setExecutionMode(false)
                        .build();
        var manager = (WebStudioWorkspaceRelatedDependencyManager) factory.getDependencyManager();
        var project = AbstractDependencyManager.buildResolvedDependency(factory.getProjectDescriptor());
        var set = new CompletableFuture<Void>();
        var left = new CompletableFuture<Locale>();
        try {
            manager.loadDependencyAsync(project, compiled -> {
                LocaleUtil.setUserLocale(Locale.of("zz"));
                set.complete(null);
            });
            manager.loadDependencyAsync(project, compiled -> left.complete(LocaleUtil.getUserLocale()));

            set.get(30, TimeUnit.SECONDS);
            assertEquals(Locale.getDefault(), left.get(30, TimeUnit.SECONDS));
        } finally {
            manager.shutdown();
        }
    }

    @Test
    void aBackgroundLoadThatFailsUnexpectedlyStillHandsOverItsResult() throws Exception {
        var factory = new WebStudioWorkspaceRelatedSimpleProjectEngineFactoryBuilder<>()
                .setProject("test/rules/compilation")
                .setExecutionMode(false)
                .build();
        var manager = new WebStudioWorkspaceRelatedDependencyManager(List.of(factory.getProjectDescriptor()),
                Thread.currentThread().getContextClassLoader(), false, Map.of(), true, null, project -> null) {
            @Override
            public CompiledDependency loadDependency(ResolvedDependency dependency) {
                throw new IllegalStateException("The compiler is broken");
            }
        };
        var project = AbstractDependencyManager.buildResolvedDependency(factory.getProjectDescriptor());
        var handedOver = new CompletableFuture<CompiledDependency>();
        try {
            manager.loadDependencyAsync(project, handedOver::complete);

            // A compilation waits for the result: lost in the background, the failure would leave it waiting for good
            var compiled = handedOver.get(30, TimeUnit.SECONDS);
            assertSame(project, compiled.getDependency());
            assertTrue(compiled.getCompiledOpenClass().hasErrors());
        } finally {
            manager.shutdown();
        }
    }

    /**
     * Reloads modules of a project while the whole project is loaded in the background, again and again at once. Every
     * load succeeds.
     */
    // The random pause varies the interleaving of the concurrent loads.
    @SuppressWarnings("java:S2925")
    @Test
    void test() throws ProjectResolvingException, InterruptedException {
        var factory = (WebStudioWorkspaceRelatedSimpleProjectEngineFactory<?>)
                new WebStudioWorkspaceRelatedSimpleProjectEngineFactoryBuilder<>()
                        .setProject("test/rules/compilation")
                        .setExecutionMode(false)
                        .build();
        var manager = (WebStudioWorkspaceRelatedDependencyManager) factory.getDependencyManager();
        var project = AbstractDependencyManager.buildResolvedDependency(factory.getProjectDescriptor());
        var rnd = new Random();

        final var times = 200;
        var tasks = new CountDownLatch(times);
        var backgroundLoads = new CountDownLatch(times / 4);
        var compiled = new AtomicLong(0);
        var failure = new AtomicReference<Throwable>();
        var executorService = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors() * 5);
        try {
            for (var i = 0; i < times; i++) {
                var reloadModule = i % 4 != 0;
                executorService.execute(() -> {
                    try {
                        if (reloadModule) {
                            reload(manager, "Module" + (rnd.nextInt(3) + 1));
                        } else {
                            Thread.sleep(rnd.nextInt(50));
                            manager.loadDependencyAsync(project, e -> {
                                if (!e.getCompiledOpenClass().hasErrors()) {
                                    compiled.incrementAndGet();
                                }
                                backgroundLoads.countDown();
                            });
                        }
                    } catch (Exception e) {
                        failure.compareAndSet(null, e);
                    } finally {
                        tasks.countDown();
                    }
                });
            }
            var done = tasks.await(5, TimeUnit.MINUTES) && backgroundLoads.await(5, TimeUnit.MINUTES);

            if (failure.get() != null) {
                fail("A load failed.", failure.get());
            }
            assertTrue(done, "The loads did not finish in time.");
            assertEquals(times / 4, compiled.get(), "Unexpected number of successful compilations");
        } finally {
            executorService.shutdownNow();
            manager.shutdown();
        }
    }

    private static void reload(WebStudioWorkspaceRelatedDependencyManager manager, String module)
            throws OpenLCompilationException {
        var dependency = manager
                .resolveDependency(new Dependency(DependencyType.MODULE, new IdentifierNode(null, null, module, null)),
                        false)
                .iterator()
                .next();
        manager.reset(dependency);
        manager.loadDependency(dependency);
    }

    /** A trace runs on after its project is let go of, and may need a class of a library for the first time. */
    @Test
    void theClassLoadersKeptOpenAreClosedOnceTheLastKeeperEnds(@TempDir Path folder) throws Exception {
        var project = projectWithResources(folder);
        var manager = new WebStudioWorkspaceRelatedDependencyManager(List.of(project),
                Thread.currentThread().getContextClassLoader(), false, Map.of(), true, null, any -> null);
        var classLoader = manager.getExternalJarsClassLoader(project);
        var first = manager.keepClassLoaders();
        var second = manager.keepClassLoaders();

        manager.shutdown();
        assertNotNull(classLoader.findResource("first.txt"));

        first.run();
        first.run();
        assertNotNull(classLoader.findResource("second.txt"), "the other keeper needs it still");

        second.run();
        assertNull(classLoader.findResource("first.txt"));
    }

    @Test
    void aClassLoaderNobodyKeepsIsClosedAtOnce(@TempDir Path folder) throws Exception {
        var project = projectWithResources(folder);
        var manager = new WebStudioWorkspaceRelatedDependencyManager(List.of(project),
                Thread.currentThread().getContextClassLoader(), false, Map.of(), true, null, any -> null);
        var classLoader = manager.getExternalJarsClassLoader(project);
        manager.keepClassLoaders().run();

        manager.shutdown();

        assertNull(classLoader.findResource("first.txt"));
    }

    private static ProjectDescriptor projectWithResources(Path folder) throws IOException {
        Files.writeString(folder.resolve("first.txt"), "1");
        Files.writeString(folder.resolve("second.txt"), "2");
        var project = new ProjectDescriptor();
        project.setName("Rating");
        project.setProjectFolder(folder);
        return project;
    }
}
