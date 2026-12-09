package org.openl.rules.tbasic.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.rules.tbasic.runtime.operations.NopOperation;
import org.openl.rules.tbasic.runtime.operations.RuntimeOperation;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.SimpleVM;

class TestTBasicVM {

    @Test
    void test1() {
        var tvm = new TBasicVM(JavaOpenClass.STRING, List.of(new NopOperation()), Map.of());

        tvm.run(environment(tvm));
    }

    @Test
    void voidAlgorithmReturnsNull() {
        var tvm = new TBasicVM(JavaOpenClass.VOID, List.of(returning(5)), Map.of());

        assertNull(tvm.run(environment(tvm)));
    }

    @Test
    void functionOfVoidAlgorithmReturnsItsValue() {
        var tvm = new TBasicVM(JavaOpenClass.VOID, List.of(new NopOperation()), Map.of());

        assertEquals(5, tvm.run(List.of(returning(5)), Map.of(), environment(tvm)));
    }

    private static TBasicContextHolderEnv environment(TBasicVM tvm) {
        return new TBasicContextHolderEnv(new SimpleVM().getRuntimeEnv(), null, new Object[0], tvm);
    }

    private static RuntimeOperation returning(Object value) {
        return new RuntimeOperation() {
            @Override
            public Result execute(TBasicContextHolderEnv environment, Object param) {
                return new Result(ReturnType.RETURN, value);
            }
        };
    }
}
