package org.openl.rules.tbasic;

import lombok.Getter;
import lombok.Setter;

import org.openl.meta.StringValue;
import org.openl.util.StringUtils;

public class AlgorithmRow {
    @Setter
    private StringValue label;
    @Setter
    private StringValue description;
    @Setter
    private StringValue operation;
    @Setter
    private StringValue condition;
    @Setter
    private StringValue action;
    @Setter
    private StringValue before;
    @Setter
    private StringValue after;
    @Getter
    @Setter
    private int operationLevel;
    @Getter
    @Setter
    private int rowNumber;

    public StringValue getAction() {
        if (action == null) {
            action = new StringValue(StringUtils.EMPTY);
        }
        return action;
    }

    public StringValue getAfter() {
        if (after == null) {
            after = new StringValue(StringUtils.EMPTY);
        }
        return after;
    }

    public StringValue getBefore() {
        if (before == null) {
            before = new StringValue(StringUtils.EMPTY);
        }
        return before;
    }

    public StringValue getCondition() {
        if (condition == null) {
            condition = new StringValue(StringUtils.EMPTY);
        }
        return condition;
    }

    public StringValue getDescription() {
        if (description == null) {
            description = new StringValue(StringUtils.EMPTY);
        }
        return description;
    }

    public StringValue getLabel() {
        if (label == null) {
            label = new StringValue(StringUtils.EMPTY);
        }
        return label;
    }

    public StringValue getOperation() {
        if (description == null) {
            description = new StringValue(StringUtils.EMPTY);
        }
        return operation;
    }

    @Override
    public String toString() {
        var delimeter = " | ";
        return label + delimeter + description + delimeter + operation + delimeter + condition + delimeter + action
                + delimeter;
    }
}
