package org.openl.studio.projects.service.trace;

import static org.openl.studio.projects.service.ExecutableMethods.getDb;

import java.util.HashMap;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import org.openl.CompiledOpenClass;
import org.openl.rules.data.IDataBase;
import org.openl.rules.testmethod.TestDescription;
import org.openl.rules.testmethod.TestSuite;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.ui.KeptLibraries;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.projects.model.ExecutionValueMapper;
import org.openl.studio.projects.service.DispatchedVersionCheck;
import org.openl.types.IOpenMethod;

/**
 * Builds a debug session and runs it on a dedicated worker thread.
 *
 * <p>The compiled class and classloader are captured once, then the test suite is invoked directly on
 * the worker via {@code invokeSequentially}. This never enters {@code ProjectModel.traceElement}, so the
 * project monitor is not held while execution is suspended.
 */
@Service
@RequiredArgsConstructor
public class TraceDebugServiceImpl implements TraceDebugService {

    private final TableInputParserService inputParserService;

    @Override
    public DebugSession startSession(TraceDebugStartRequest request) {
        var compiled = compiledOf(request);
        var libraries = request.projectModel().keepLibraries();
        var started = false;
        try {
            // Another request may have closed the project, or compiled it again, before its libraries were kept.
            if (compiled == null || compiledOf(request) != compiled) {
                throw new ConflictException("project.replaced.message");
            }
            var session = startSession(request, compiled, libraries);
            started = true;
            return session;
        } finally {
            if (!started) {
                libraries.release();
            }
        }
    }

    private DebugSession startSession(TraceDebugStartRequest request,
                                      CompiledOpenClass compiled,
                                      KeptLibraries libraries) {
        var openClass = compiled.getOpenClassWithErrors();
        var classLoader = compiled.getClassLoader();

        var testSuite = buildTestSuite(request);

        var debugger = new TraceDebugger(request.listener());
        debugger.setBreakpoints(request.breakpoints());
        debugger.setWatches(request.watches());
        debugger.setBreakOnErrors(request.breakOnErrors());
        // Build the export replay's suite lazily, only if "Trace into File" is actually used. Building it
        // eagerly held a full second copy of the parsed input for the whole session — large for a big request,
        // and wasted whenever the run is never exported. Building it on demand also gives a distinct suite, so
        // the export never re-enters the interactive suite while its worker is parked mid-run. It runs the method,
        // the class and the data the trace started with: the model of the session may hold another project by then.
        var tracedMethod = testSuite.getTest(0).getTestedMethod();
        var db = getDb(request.projectModel(), request.currentOpenedModule());
        var caseKeys = caseKeysOf(request, testSuite);
        var session = new DebugSession(request.projectId(), request.tableId(), debugger, classLoader,
                tracer -> replaySuite(request, tracedMethod, db).invokeSequentially(openClass, 1, tracer),
                caseKeys,
                request.sessionId(),
                libraries);

        debugger.start("trace-debug-" + request.tableId(), classLoader, request.stopAtEntry(), request.profiling(),
                request.detailedTitles(), () -> testSuite.invokeSequentially(openClass, 1, debugger.tracer()));
        return session;
    }

    private static @Nullable CompiledOpenClass compiledOf(TraceDebugStartRequest request) {
        return request.currentOpenedModule()
                ? request.projectModel().getOpenedModuleCompiledOpenClass()
                : request.projectModel().getCompiledOpenClass();
    }

    TestSuite buildTestSuite(TraceDebugStartRequest request) {
        if (request.method() instanceof TestSuiteMethod testSuiteMethod) {
            return firstCaseOf(testSuiteMethod, request.testRanges());
        }
        var parsed = parseInput(request);
        var selection = DispatchedVersionCheck.select(request.projectModel(), request.method(),
                request.table().getUri(), parsed.runtimeContext(), parsed.params(), request.currentOpenedModule());
        var resolvedMethod = selection.executable();
        if (resolvedMethod == null) {
            throw new IllegalStateException("Failed to resolve method for table: " + request.table().getUri());
        }
        inputParserService.validateInput(parsed, selection);
        var db = getDb(request.projectModel(), request.currentOpenedModule());
        return new TestSuite(new TestDescription(resolvedMethod, parsed.runtimeContext(), parsed.params(), db));
    }

    /** The traced case built anew, with input values of its own, on what the trace started with. */
    private TestSuite replaySuite(TraceDebugStartRequest request, IOpenMethod tracedMethod, @Nullable IDataBase db) {
        if (request.method() instanceof TestSuiteMethod testSuiteMethod) {
            return firstCaseOf(testSuiteMethod, request.testRanges());
        }
        var parsed = parseInput(request);
        return new TestSuite(new TestDescription(tracedMethod, parsed.runtimeContext(), parsed.params(), db));
    }

    private TableInputParserService.ParseResult parseInput(TraceDebugStartRequest request) {
        return inputParserService.parseInput(request.inputJson(), request.method(), request.objectMapper());
    }

    /**
     * The one test case to trace. Several cases just stack in the tree and rarely help, so a requested range, or the
     * whole suite, collapses to its first case.
     */
    private static TestSuite firstCaseOf(TestSuiteMethod method, @Nullable String testRanges) {
        return new TestSuite(method, firstTestIndex(method, testRanges));
    }

    /**
     * The key each parameter of the traced case is referred to by in its data table, by parameter name.
     *
     * <p>A test table names a driver by the key of the data table it takes the driver from; the trace shows the
     * root frame's parameters by those keys, as the case list does. Resolved here, from the case as it was read,
     * so a key of the data table's own - a row number - is still answered once the trace holds copies of the
     * values.
     *
     * <p>An input typed in for a rule table names no data table row, so it carries no keys - whatever field its
     * type is indexed by. Neither does a parameter the case gives no key for.
     */
    private static Map<String, String> caseKeysOf(TraceDebugStartRequest request, TestSuite testSuite) {
        if (!(request.method() instanceof TestSuiteMethod)) {
            return Map.of();
        }
        var keys = new HashMap<String, String>();
        // The suite holds the one case traced.
        for (var param : testSuite.getTest(0).getExecutionParams()) {
            var key = ExecutionValueMapper.keyOf(param);
            if (key != null) {
                keys.put(param.getName(), key);
            }
        }
        return Map.copyOf(keys);
    }

    /** The single test case to trace: the first of the requested range, or the first case for the whole suite. */
    static int firstTestIndex(TestSuiteMethod method, @Nullable String testRanges) {
        if (testRanges == null) {
            return 0;
        }
        var indices = method.getIndices(testRanges);
        return indices.length > 0 ? indices[0] : 0;
    }
}
