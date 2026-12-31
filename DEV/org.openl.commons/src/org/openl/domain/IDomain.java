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

    /**
     * Gives the values of the domain, in its order, as a new array of the given type.
     *
     * <p>Each date in the array belongs to the caller. Changing it leaves the domain unchanged.
     *
     * <p>The type can be primitive: a domain of {@code Integer} values gives an {@code int[]}.
     *
     * @param componentType the type of the elements of the array
     */
    Object toArray(Class<?> componentType);

}
