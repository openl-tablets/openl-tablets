package org.openl.rules.tbasic.runtime.operations;

import java.lang.reflect.Array;
import java.util.Iterator;
import java.util.stream.IntStream;

import org.openl.rules.tbasic.runtime.Result;
import org.openl.rules.tbasic.runtime.ReturnType;
import org.openl.rules.tbasic.runtime.TBasicContextHolderEnv;
import org.openl.util.ArrayElements;

/**
 * Created by dl on 9/10/14.
 */
public class DeclareIteratorOperation extends RuntimeOperation {

    private final String elementName;

    // OperationFactory passes the operation parameters to the constructor by position, so the label stays first.
    @SuppressWarnings("java:S1172")
    public DeclareIteratorOperation(String label, String elementName) {
        this.elementName = elementName;
    }

    @Override
    public Result execute(TBasicContextHolderEnv environment, Object param) {
        var iterator = getIterator(param);
        environment.getTbasicTarget().setOwnFieldValue(IteratorNextOperation.ITERATOR + elementName, iterator);

        return new Result(ReturnType.NEXT, iterator);
    }

    private Iterator getIterator(Object param) {
        if (param.getClass().isArray()) {
            return IntStream.range(0, Array.getLength(param)).mapToObj(i -> ArrayElements.get(param, i)).iterator();
        }

        // Will never happen, as the type of the variable will be checked at
        // compile time.
        // See
        // org.openl.rules.tbasic.compile.AlgorithmCompiler.declareArrayElement()
        //
        throw new IllegalArgumentException("The parameter should be iterable");
    }
}
