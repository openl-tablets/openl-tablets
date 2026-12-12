package org.openl.rules.core.ce;

import java.io.Serial;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.rules.tbasic.runtime.TBasicContextHolderEnv;
import org.openl.rules.vm.ce.SimpleRulesRuntimeEnvMT;
import org.openl.vm.IRuntimeEnv;
import org.openl.vm.SimpleRuntimeEnv;

public final class ServiceMT {

    private final AtomicReference<ForkJoinPool> forkJoinPool = new AtomicReference<>();

    private static final class ServiceMTHolder {
        private static final ServiceMT INSTANCE = new ServiceMT();
    }

    public static ServiceMT getInstance() {
        return ServiceMTHolder.INSTANCE;
    }

    private ForkJoinPool pool() {
        var pool = forkJoinPool.get();
        if (pool == null || pool.isShutdown()) {
            synchronized (this) {
                pool = forkJoinPool.get();
                if (pool == null || pool.isShutdown()) {
                    pool = new ForkJoinPool(Runtime.getRuntime().availableProcessors());
                    forkJoinPool.set(pool);
                }
            }
        }
        return pool;
    }

    /**
     * Shuts down the parallel-execution pool and waits briefly for its worker threads to terminate.
     *
     * <p>Call this when the owning context is closed (e.g. on web application undeploy) so the pool threads do not
     * outlive it — the servlet container reports such threads as a leak. A later {@link #execute(IRuntimeEnv, Runnable)}
     * lazily recreates the pool.
     */
    public void shutdown() {
        ForkJoinPool pool;
        synchronized (this) {
            pool = forkJoinPool.getAndSet(null);
        }
        if (pool == null) {
            return;
        }
        pool.shutdown();
        try {
            if (!pool.awaitTermination(10, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public void execute(IRuntimeEnv env, Runnable runnable) {
        if (env.getTracer().isTracing()) { // Avoid parallelism for tracing
            runnable.run(env);
            return;
        }
        var simpleRuntimeEnv = extractSimpleRulesRuntimeEnv(env);
        // The default context takes the locale of this thread, so it is made before a worker copies the contexts
        simpleRuntimeEnv.getContext();
        var action = new RunnableRecursiveAction(runnable,
                simpleRuntimeEnv,
                Thread.currentThread().getContextClassLoader());
        simpleRuntimeEnv.pushAction(action);
        if (simpleRuntimeEnv instanceof SimpleRulesRuntimeEnvMT) {
            action.fork();
        } else {
            try {
                pool().execute(action);
            } catch (RejectedExecutionException e) {
                // The pool can be shut down concurrently (e.g. on context close) between pool() and execute(). Run the
                // already-pushed action inline so it still completes and join() does not block on an unscheduled task.
                action.quietlyInvoke();
            }
        }
    }

    public void join(IRuntimeEnv env) {
        var simpleRuntimeEnv = extractSimpleRulesRuntimeEnv(env);
        try {
            while (simpleRuntimeEnv.joinActionIfExists()) {
                // each call joins one forked action
            }
        } finally {
            while (simpleRuntimeEnv.cancelActionIfExists()) {
                // each call cancels one action that is not joined
            }
        }
    }

    private static SimpleRuntimeEnv extractSimpleRulesRuntimeEnv(IRuntimeEnv env) {
        if (env instanceof TBasicContextHolderEnv holderEnv) {
            return extractSimpleRulesRuntimeEnv(holderEnv.getEnv());
        }
        return (SimpleRuntimeEnv) env;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class RunnableRecursiveAction extends RecursiveAction {
        @Serial
        private static final long serialVersionUID = -6827837658658403954L;
        private final transient Runnable runnable;
        private final transient SimpleRuntimeEnv env;
        private final transient ClassLoader classLoader;

        @Override
        protected void compute() {
            final var oldClassLoader = Thread.currentThread().getContextClassLoader();
            try {
                Thread.currentThread().setContextClassLoader(classLoader);
                if (env instanceof SimpleRulesRuntimeEnvMT) {
                    runnable.run(env.clone());
                } else {
                    runnable.run(new SimpleRulesRuntimeEnvMT(env));
                }
            } finally {
                Thread.currentThread().setContextClassLoader(oldClassLoader);
            }
        }
    }
}
