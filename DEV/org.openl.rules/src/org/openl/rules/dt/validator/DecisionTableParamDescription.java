package org.openl.rules.dt.validator;

import lombok.Getter;

import org.openl.domain.IDomain;
import org.openl.types.IOpenClass;
import org.openl.types.IParameterDeclaration;

@Getter
public class DecisionTableParamDescription {

    private final IParameterDeclaration parameterDeclaration;
    private final IDomain<?> domain;
    private final IOpenClass newType;

    public DecisionTableParamDescription(IParameterDeclaration parameterDeclaration, IOpenClass newType) {
        this.parameterDeclaration = parameterDeclaration;
        this.newType = newType;
        this.domain = this.parameterDeclaration.getType().getDomain();
    }
}
