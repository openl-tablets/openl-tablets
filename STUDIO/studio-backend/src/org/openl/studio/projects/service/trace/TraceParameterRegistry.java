package org.openl.studio.projects.service.trace;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import org.openl.rules.testmethod.ParameterWithValueDeclaration;
import org.openl.rules.ui.WorkspaceResetEvent;
import org.openl.studio.session.ClientSessionScope;

/**
 * Client-scoped registry for storing trace parameters for lazy loading.
 * <p>
 * This registry stores large parameter values that are not included in the initial
 * trace response to reduce payload size. Parameters are registered during trace
 * node mapping and can be retrieved later via their unique ID when the client
 * requests the full value.
 * </p>
 * <p>
 * The registry is client-scoped, meaning each client — a browser session or the credentials of a stateless
 * client — has its own isolated parameter storage. Parameters are cleared when a new trace execution starts or
 * when the trace is explicitly released.
 * </p>
 */
@Slf4j
@Component
@ClientSessionScope
public class TraceParameterRegistry {

    private final AtomicInteger counter = new AtomicInteger(0);
    private final Map<Integer, ParameterWithValueDeclaration> parameters = new ConcurrentHashMap<>();

    /**
     * Registers a parameter and returns its unique ID.
     *
     * @param param the parameter to register
     * @return unique ID for later retrieval
     */
    public int register(ParameterWithValueDeclaration param) {
        var id = counter.incrementAndGet();
        parameters.put(id, param);
        return id;
    }

    /**
     * Gets a parameter by its ID.
     *
     * @param id the parameter ID
     * @return the parameter, or null if not found
     */
    public @Nullable ParameterWithValueDeclaration get(int id) {
        return parameters.get(id);
    }

    /**
     * Clears all registered parameters.
     *
     * <p>The id counter is not reset: keeping it monotonic across traces means a stale id held by the client
     * from a previous run is not found (404) rather than silently resolving to a different trace's parameter.
     */
    public void clear() {
        parameters.clear();
    }

    /**
     * Drop cached trace parameters when the session workspace is reset: they reference
     * values from a trace computed against the previous compiled state.
     */
    @EventListener
    public void onWorkspaceReset(@NonNull WorkspaceResetEvent event) {
        try {
            clear();
        } catch (Exception e) {
            log.warn("onWorkspaceReset failed", e);
        }
    }
}
