package org.openl.rules.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks rules functions that give the same result for the same arguments and change nothing.
 *
 * <p>A call of such a function with constants only is computed once, when the rules compile, if its result is a
 * value that nothing can change: a text, a boolean or a number. A call that fails on its constants is reported with
 * a warning when the rules compile.
 *
 * <p>On a class, the mark covers every function of the class. A function that reads the clock, a random number or
 * anything else outside its arguments is excluded with {@code @Pure(false)}.
 *
 * @author Yury Molchan
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface Pure {

    /** Whether the function is pure. {@code false} excludes a function of a class marked as pure. */
    boolean value() default true;
}
