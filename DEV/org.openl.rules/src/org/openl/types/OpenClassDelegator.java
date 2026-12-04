package org.openl.types;


import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;


@RequiredArgsConstructor
public class OpenClassDelegator implements IOpenClass {
    @Delegate
    @Getter
    private final IOpenClass delegate;
}
