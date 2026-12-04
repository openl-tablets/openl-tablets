package org.openl.itest.common;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ExpectedLogValues {
    private String request;
    private String response;
    private String methodName;
    private String serviceName;
    private String publisherType;
    private boolean responseProvided;

    public ExpectedLogValues(String request,
                             String response,
                             String methodName,
                             String serviceName,
                             String publisherType) {
        this.request = request;
        this.response = response;
        this.methodName = methodName;
        this.serviceName = serviceName;
        this.publisherType = publisherType;
        this.responseProvided = response != null;
    }
}
