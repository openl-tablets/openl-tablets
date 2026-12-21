package org.openl.rules.validation;

import java.util.List;

import org.openl.message.OpenLMessage;

/** A check of the {@link Linter}. It tells what the tables of a whole compiled project do not need. */
interface LintCheck {

    /**
     * Checks the modules of the project. A check does not change the compilation.
     *
     * @return the messages, which are {@link org.openl.message.OpenLLintMessage}
     */
    List<OpenLMessage> check(LintScope scope);
}
