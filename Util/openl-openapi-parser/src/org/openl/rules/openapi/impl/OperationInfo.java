package org.openl.rules.openapi.impl;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@Getter
public class OperationInfo {
    private final String method;
    private final String produces;
    private final String consumes;

}
