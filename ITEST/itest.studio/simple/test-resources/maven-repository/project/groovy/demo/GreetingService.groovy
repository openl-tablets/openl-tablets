package demo

import com.example.rating.GreetingApi

import org.openl.rules.ruleservice.core.interceptors.annotations.ServiceCallBeforeInterceptor

interface GreetingService extends GreetingApi {

    @ServiceCallBeforeInterceptor(SkipCallLog.class)
    Object goodbye(String name)
}
