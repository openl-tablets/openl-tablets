package demo

import java.lang.reflect.Method

import org.openl.rules.itest.CallLog
import org.openl.rules.ruleservice.core.interceptors.ServiceMethodBeforeAdvice

class SkipCallLog implements ServiceMethodBeforeAdvice {

    @Override
    void before(Method interfaceMethod, Object proxy, Object... args) {
        CallLog.skip()
    }
}
