/**
 * Created Apr 6, 2007
 */
package org.openl.domain;

/**
 * @author snshor
 */

public interface IDomain<T> extends Iterable<T> {

    /**
     * @return true if object belongs to this domain
     */
    boolean selectObject(T obj);

}
