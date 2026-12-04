package org.openl.rules.tbasic.runtime.operations;

import org.openl.rules.tbasic.runtime.Result;
import org.openl.rules.tbasic.runtime.ReturnType;
import org.openl.rules.tbasic.runtime.TBasicContextHolderEnv;

/**
 * Empty operation. Do nothing.
 *
 * @author User
 */
public class NopOperation extends RuntimeOperation {

    @Override
    public Result execute(TBasicContextHolderEnv environment, Object param) {
        // do nothing
        return new Result(ReturnType.NEXT);
    }

}
