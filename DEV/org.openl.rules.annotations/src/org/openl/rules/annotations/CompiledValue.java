package org.openl.rules.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a type whose values are built from simpler ones, such as a pattern from its text or a matrix from an array.
 * <p>
 * A rules function takes the value as a parameter of this type, and rules pass the simpler value to it. The value is
 * built once when the rules compile if the call writes the simpler one as a constant, and an invalid one is a
 * compilation error on the argument. A value from a variable is built when the call runs.
 * <p>
 * The type is immutable and safe to share between threads. For every type it is built from, it declares a
 * {@code public static T of(S)}, which keeps nothing of a mutable argument and throws an
 * {@link IllegalArgumentException} with the reason as its message for an invalid one.
 * <p>
 * A type that gives no value for an invalid argument known at runtime alone, instead of failing the call, declares a
 * {@code public static T orNull(S)} next to {@code of}. It returns {@code null} for such an argument, and builds the
 * values when the call runs. A constant is still built with {@code of}, so an invalid one is still reported.
 *
 * @author Yury Molchan
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface CompiledValue {

    /**
     * What a value of the type is called in the message of an invalid one, such as {@code Pattern} in
     * {@code Pattern '[a-A]' of the function 'like' is not valid: Illegal character range.}
     */
    String value();
}
