/*
 * Created on Jul 25, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.binding.impl;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.binding.ILocalVar;
import org.openl.binding.exception.DuplicatedVarException;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenClass;
import org.openl.types.NullOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class LocalFrameBuilder {
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static class LocalVar implements ILocalVar {
        private final String namespace;
        private final String name;
        private final int indexInLocalFrame;
        private final IOpenClass type;

        @Override
        public Object get(Object target, IRuntimeEnv env) {
            var res = env.getLocalFrame()[indexInLocalFrame];

            return res != null ? res : getType().nullObject();

        }

        @Override
        public IOpenClass getDeclaringClass() {
            return NullOpenClass.the;
        }

        @Override
        public String getDisplayName(int mode) {
            return name;
        }

        @Override
        public int getIndexInLocalFrame() {
            return indexInLocalFrame;
        }

        @Override
        public IMemberMetaInfo getInfo() {
            return null;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public String getNamespace() {
            return namespace;
        }

        @Override
        public IOpenClass getType() {
            return type;
        }

        @Override
        public boolean isConst() {
            return false;
        }

        @Override
        public boolean isReadable() {
            return true;
        }

        @Override
        public boolean isStatic() {
            return false;
        }

        @Override
        public boolean isWritable() {
            return true;
        }

        @Override
        public void set(Object target, Object value, IRuntimeEnv env) {
            env.getLocalFrame()[indexInLocalFrame] = value;
        }

        @Override
        public String toString() {
            return "~" + name;
        }

    }

    private final LinkedList<List<ILocalVar>> localFrames = new LinkedList<>();
    @Getter
    private int localVarFrameSize;

    public ILocalVar addVar(String namespace, String name, IOpenClass type) throws DuplicatedVarException {
        var localVar = findLocalVar(namespace, name, true);
        if (localVar != null) {
            throw new DuplicatedVarException(null, name);
        }

        localVar = new LocalVar(namespace, name, currentFrameSize(), type);
        localFrames.peek().add(localVar);
        return localVar;
    }

    public int currentFrameSize() {
        var sum = 0;
        for (List<ILocalVar> element : localFrames) {
            sum += element.size();
        }
        return sum;
    }

    public ILocalVar findLocalVar(String namespace, String varname, boolean strictMatch) {
        for (List<ILocalVar> frame : localFrames) {
            for (ILocalVar localVar : frame) {
                var s1 = localVar.getNamespace();
                if ((strictMatch && localVar.getName().equals(varname) || !strictMatch && localVar.getName()
                        .equalsIgnoreCase(varname)) && (Objects.equals(s1, namespace))) {
                    return localVar;
                }
            }
        }

        return null;

    }

    public List<ILocalVar> getTopFrame() {
        return localFrames.peek();
    }

    public void popLocalVarcontext() {
        localVarFrameSize = Math.max(localVarFrameSize, currentFrameSize());
        localFrames.pop();
    }

    public void pushLocalVarContext() {
        localFrames.push(new ArrayList<>());
    }

}
