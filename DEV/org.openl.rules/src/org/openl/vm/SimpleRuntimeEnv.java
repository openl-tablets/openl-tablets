package org.openl.vm;

import java.lang.ref.SoftReference;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Queue;
import java.util.concurrent.RecursiveAction;

import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import org.openl.IOpenRunner;
import org.openl.rules.context.RulesRuntimeContextFactory;
import org.openl.rules.lang.xls.binding.wrapper.IRulesMethodWrapper;
import org.openl.runtime.IRuntimeContext;
import org.openl.types.IOpenClass;

public class SimpleRuntimeEnv implements IRuntimeEnv {

    private static final Object[] NO_PARAMS = {};
    // Shared by the environments that have checked no alias value yet
    private static final SoftReference<CheckedAliasValues> NO_ALIAS_VALUES = new SoftReference<>(null);
    private static final Object NULL_THIS = new Object();

    @Getter
    private final IOpenRunner runner;
    // A call rarely nests deep, and the stacks grow when it does
    private static final int USUAL_DEPTH = 4;

    protected final ArrayDeque<Object> thisStack = new ArrayDeque<>(USUAL_DEPTH);
    protected final ArrayDeque<Object[]> frameStack = new ArrayDeque<>(USUAL_DEPTH);
    /** The contexts of the call. While it is empty, the context is the default one, made when it is asked for. */
    protected Deque<IRuntimeContext> contextStack;
    @Getter
    @Setter
    private IOpenClass topClass;
    @Getter
    @Setter
    private IRulesMethodWrapper methodWrapper;
    private Queue<RecursiveAction> actionStack;
    @Getter
    private Tracer tracer = Tracer.NONE;
    // Replaced on the first alias value an execution checks
    private SoftReference<CheckedAliasValues> checkedAliasValues = NO_ALIAS_VALUES;

    public SimpleRuntimeEnv() {
        this.runner = SimpleRunner.SIMPLE_RUNNER;
        this.contextStack = new ArrayDeque<>(1);
        pushLocalFrame(NO_PARAMS);
    }

    SimpleRuntimeEnv(IOpenRunner runner, int frameSize, Object[] params) {
        Object[] aLocalFrame = new Object[frameSize];
        this.runner = runner;
        contextStack = new ArrayDeque<>(1);
        System.arraycopy(params, 0, aLocalFrame, 0, params.length);
        pushLocalFrame(aLocalFrame);
    }

    public Deque<IRuntimeContext> cloneContextStack() {
        // the copy shares the default context too: another thread would make it of another locale
        getContext();
        return new ArrayDeque<>(contextStack);
    }

    private IRuntimeContext buildDefaultRuntimeContext() {
        return RulesRuntimeContextFactory.buildRulesRuntimeContext();
    }

    public void pushAction(RecursiveAction action) {
        if (actionStack == null) {
            actionStack = new ArrayDeque<>();
        }
        actionStack.add(action);
    }

    public boolean joinActionIfExists() {
        if (actionStack != null && !actionStack.isEmpty()) {
            var action = actionStack.poll();
            action.join();
            return true;
        }
        return false;
    }

    public boolean cancelActionIfExists() {
        if (actionStack != null && !actionStack.isEmpty()) {
            var action = actionStack.poll();
            action.cancel(true);
            return true;
        }
        return false;
    }

    public SimpleRuntimeEnv(SimpleRuntimeEnv env) {
        this.runner = SimpleRunner.SIMPLE_RUNNER;
        contextStack = env.cloneContextStack();
        pushThis(env.getThis());
        pushLocalFrame(env.getLocalFrame());
        this.tracer = env.tracer;
        // A copy starts a run of its own: the method in flight and the actions it forked stay with the original.
        this.topClass = null;
        this.methodWrapper = null;
        this.actionStack = null;
    }

    @Override
    public Object[] getLocalFrame() {
        return frameStack.peek();
    }

    @Override
    public @Nullable Object getThis() {
        return fromStack(thisStack.peek());
    }

    @Override
    public Object[] popLocalFrame() {
        return frameStack.pop();
    }

    @Override
    public @Nullable Object popThis() {
        return fromStack(thisStack.pop());
    }

    // The stack cannot hold null, so a null target is kept as NULL_THIS
    private static @Nullable Object fromStack(@Nullable Object thisObject) {
        return thisObject == NULL_THIS ? null : thisObject;
    }

    @Override
    public void pushLocalFrame(Object[] frame) {
        frameStack.push(frame);
    }

    @Override
    public void pushThis(@Nullable Object thisObject) {
        thisStack.push(thisObject == null ? NULL_THIS : thisObject);
    }

    @Override
    public IRuntimeContext getContext() {
        var context = contextStack.peek();
        if (context == null) {
            context = buildDefaultRuntimeContext();
            contextStack.push(context);
        }
        return context;
    }

    @Override
    public void setContext(IRuntimeContext context) {
        contextStack.clear();
        if (context != null) {
            contextStack.push(context);
        }
    }

    @Override
    public IRuntimeContext popContext() {
        getContext();
        return contextStack.pop();
    }

    @Override
    public void pushContext(IRuntimeContext context) {
        // the default context stays under the pushed one
        getContext();
        contextStack.push(context);
    }

    @Override
    public boolean isContextManagingSupported() {
        return true;
    }

    // Public method kept for compatibility; it delegates to copy(), the copy constructor.
    // copy() builds the copy through the copy constructor, so super.clone() is not called.
    @SuppressWarnings({"java:S2975", "java:S1182"})
    @Override
    public IRuntimeEnv clone() {
        return copy();
    }

    public SimpleRuntimeEnv copy() {
        return new SimpleRuntimeEnv(this);
    }

    @Override
    public void setTracer(Tracer tracer) {
        this.tracer = tracer == null ? Tracer.NONE : tracer;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The values are let go when memory runs short, and a copy of the environment starts without them.
     */
    @Override
    public CheckedAliasValues getCheckedAliasValues() {
        var values = checkedAliasValues.get();
        if (values == null) {
            values = new CheckedAliasValues();
            checkedAliasValues = new SoftReference<>(values);
        }
        return values;
    }
}
