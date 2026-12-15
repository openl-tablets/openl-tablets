package org.openl.binding.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import lombok.Getter;
import lombok.Setter;

import org.openl.IOpenBinder;
import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.ILocalVar;
import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.binding.exception.AmbiguousMethodException;
import org.openl.binding.exception.AmbiguousTypeException;
import org.openl.binding.exception.DuplicatedVarException;
import org.openl.binding.exception.FieldNotFoundException;
import org.openl.binding.exception.TypesCombinationNotSupportedException;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.message.OpenLMessage;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.MethodKey;

/**
 * @author snshor
 */
public class BindingContext implements IBindingContext {
    private static final Object NOT_FOUND = "NOT_FOUND";

    @Getter
    @Setter
    private IOpenBinder binder;
    @Getter
    private IOpenClass returnType;
    @Setter
    private OpenL openl;

    private final LocalFrameBuilder localFrame = new LocalFrameBuilder();
    private List<SyntaxNodeException> errors = new ArrayList<>();
    private final LinkedList<List<SyntaxNodeException>> errorStack = new LinkedList<>();

    @Getter
    private Map<String, Object> externalParams = new HashMap<>();

    private Collection<OpenLMessage> messages = new LinkedHashSet<>();
    private final LinkedList<Collection<OpenLMessage>> messagesStack = new LinkedList<>();

    @Getter
    @Setter
    private boolean executionMode;

    public BindingContext(IOpenBinder binder, IOpenClass returnType, OpenL openl) {
        this.binder = binder;
        this.returnType = returnType;
        this.openl = openl;
    }

    @Override
    public void addError(SyntaxNodeException error) {
        errors.add(error);
    }

    @Override
    public IOpenClass addType(IOpenClass type) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ILocalVar addVar(String namespace, String name, IOpenClass type) throws DuplicatedVarException {
        return localFrame.addVar(namespace, name, type);
    }

    @Override
    public IMethodCaller findMethodCaller(String namespace,
                                          String name,
                                          IOpenClass[] parTypes) throws AmbiguousMethodException {
        var key = new MethodKey(namespace + ':' + name, parTypes, true);
        Map<MethodKey, Object> methodCache = javaBinder().getMethodCache();

        synchronized (methodCache) {
            var res = methodCache.get(key);
            if (res == null) {
                var found = javaBinder().getMethodFactory()
                        .getMethodCaller(namespace, name, parTypes, javaBinder().getCastFactory());
                methodCache.put(key, found == null ? NOT_FOUND : found);
                return found;
            }
            if (res == NOT_FOUND) {
                return null;
            }
            return (IMethodCaller) res;
        }
    }

    @Override
    public IOpenClass findType(String typeName) throws AmbiguousTypeException {
        return javaBinder().getTypeFactory().getType(typeName);
    }

    @Override
    public IOpenClass combineTypes(IOpenClass... openClasses) throws TypesCombinationNotSupportedException {
        throw new TypesCombinationNotSupportedException(Arrays.asList(openClasses));
    }

    @Override
    public IOpenField findVar(String namespace, String name, boolean strictMatch) throws AmbiguousFieldException {
        var localVar = localFrame.findLocalVar(namespace, name, strictMatch);
        if (localVar != null) {
            return localVar;
        }

        return javaBinder().getVarFactory().getVar(namespace, name, strictMatch);
    }

    @Override
    public IOpenCast getCast(IOpenClass from, IOpenClass to) {

        return javaBinder().getCastFactory().getCast(from, to);
    }

    @Override
    public IOpenClass findClosestClass(IOpenClass openClass1, IOpenClass openClass2) {
        return javaBinder().getCastFactory().findClosestClass(openClass1, openClass2);
    }

    @Override
    public IOpenClass findParentClass(IOpenClass openClass1, IOpenClass openClass2) {
        return javaBinder().getCastFactory().findParentClass(openClass1, openClass2);
    }

    /**
     * The binder of the expressions the context binds. Only a binder of expressions has the methods, types, variables
     * and casts the context looks up, so a context is always made with one.
     */
    private Binder javaBinder() {
        return (Binder) binder;
    }

    private static final SyntaxNodeException[] NO_ERRORS = {};

    @Override
    public SyntaxNodeException[] getErrors() {
        return errors.isEmpty() ? NO_ERRORS : errors.toArray(SyntaxNodeException.EMPTY_ARRAY);
    }

    @Override
    public int getLocalVarFrameSize() {
        return localFrame.getLocalVarFrameSize();
    }

    @Override
    public OpenL getOpenL() {
        return openl;
    }

    @Override
    public List<SyntaxNodeException> popErrors() {
        List<SyntaxNodeException> tmp = errors;
        errors = errorStack.pop();
        return tmp;
    }

    @Override
    public Collection<OpenLMessage> popMessages() {
        Collection<OpenLMessage> tmp = messages;
        messages = messagesStack.pop();
        return tmp;
    }

    @Override
    public void popLocalVarContext() {
        localFrame.popLocalVarcontext();
    }

    @Override
    public void pushErrors() {
        errorStack.push(errors);
        errors = new ArrayList<>();
    }

    @Override
    public void pushMessages() {
        messagesStack.push(messages);
        messages = new LinkedHashSet<>();
    }

    @Override
    public void pushLocalVarContext() {
        localFrame.pushLocalVarContext();
    }

    @Override
    public void setReturnType(IOpenClass type) {
        if (returnType != NullOpenClass.the) {
            throw new IllegalStateException("Cannot override return type " + returnType.getName());
        }
        returnType = type;
    }

    @Override
    public void setExternalParams(Map<String, Object> externalParams) {
        if (externalParams != null) {
            this.externalParams = new HashMap<>(externalParams);
        }
    }

    @Override
    public IOpenField findRange(String namespace,
                                String rangeStartName,
                                String rangeEndName) throws FieldNotFoundException {
        throw new FieldNotFoundException("Range:", rangeStartName + ":" + rangeEndName, null);
    }

    @Override
    public Collection<OpenLMessage> getMessages() {
        return Collections.unmodifiableCollection(messages);
    }

    @Override
    public void addMessage(OpenLMessage message) {
        messages.add(message);
    }

    @Override
    public void addMessages(Collection<OpenLMessage> messages) {
        for (OpenLMessage message : messages) {
            addMessage(message);
        }
    }
}
