package org.openl.studio.projects.lock;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an operation that opens the project, changes it or lets go of it in the session of the client.
 *
 * <p>A session holds one project open. The requests at work with another project end before the operation starts, and
 * the project named by the method's {@code RulesProject} argument is then kept for the request. An operation called
 * by another one of the same request goes on in the same turn.
 *
 * <p>Unlike a transaction, the turn does not end with the method. It ends with the request, because the answer is
 * still read from the project when the method returns.
 *
 * <p>Only a call that comes from another bean is seen. Work in the background has no request, and takes its turn with
 * {@code WebStudio.inTurn}.
 *
 * @see ProjectTurnInterceptor
 * @see org.openl.rules.ui.ProjectTurns
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface InProjectTurn {
}
