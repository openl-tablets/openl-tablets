/*
 * Created on May 9, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types;

import java.util.Collection;

import org.openl.binding.IMethodFactory;
import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.domain.IType;
import org.openl.meta.IMetaHolder;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 * <p>
 * OpenClass represents a generalized abstraction of a "class". Because we want openL to be used in a many
 * different incarnations we have made a decision to keep an OpenClass as general as possible. It should be
 * close in spirit to the <a href="https://www.w3.org/TR/rdf-schema/#ch_class">RDF:Class</a> and
 * <a href="https://www.w3.org/TR/owl2-syntax/#Classes">OWL:Class</a>.
 */

public interface IOpenClass extends IType, IMethodFactory, IMetaHolder {

    IOpenClass[] EMPTY = {};

    Collection<IOpenField> getFields();

    /**
     * Returns public fields declared in this class.
     *
     * @return map of fields declared in this class.
     */
    Collection<IOpenField> getDeclaredFields();

    IAggregateInfo getAggregateInfo();

    IOpenField getVar(String name, boolean strictMatch) throws AmbiguousFieldException;

    IOpenField getField(String name);

    /**
     * This method returns a class field by it's name; in case of strictMatch the name search will be case-sensitive. In
     * case of strictMatch == false, the search will be case-insensitive and may produce AmbiguousVarException. In the
     * future we might implement more sophisticated matching techniques to help users to deal with typos in their code
     *
     * @param name
     * @param strictMatch
     * @return
     * @since 5.0
     */
    IOpenField getField(String name, boolean strictMatch) throws AmbiguousFieldException;

    IOpenField getIndexField();

    /**
     * @return the actual Java implementation of the instance, should return primitive classes in case of int, char etc.
     */
    Class<?> getInstanceClass();

    /**
     * Returns a Java scoped name for this class. This method MUST return a class name string, which is valid for
     * {@link Class#forName(String)}. For Java classes, it equals to {@link Class#getName()).
     */
    String getJavaName();

    String getPackageName();

    @Override
    IOpenMethod getMethod(String name, IOpenClass[] classes);

    // ********* instance related methods ***********//

    /**
     * @return true if the instance of the class cannot be created
     */
    boolean isAbstract();

    /**
     * @param ioc IOpenClass to check
     * @return true if the instance of corresponding IOpenClass class belongs to the open class.
     */
    boolean isAssignableFrom(IOpenClass ioc);

    /**
     * @return true if instance is one of the class or it's superclasses. Warning: there may be a confusion in case of
     * Java primitives. Java spec says that a corresponding method of java.lang.Class will return false in case
     * of primitive types.
     */
    @Override
    boolean isInstance(Object instance);

    /**
     * This is analog of Java Class.isPrimitive(). We have a little bit different perspective on the things, and
     * consider classes as java.util.Date, java.lang.String and java.lang.Class also primitive. In general, a class is
     * considered primitive if a) it can be easily serialized/deserialized to string b) does not have read/write
     * fieldValues in java.beans sense
     * <p>
     * One of the use of the simple classes is that they provide "terminal" points in object graph discovery.
     * <p>
     * <p>
     * We do not provide (yet) an automatic discovery mechanism for "simple" classes, so it is developer's
     * responsibility to extends OpenL set of simple classes with his own
     *
     * @return
     */
    boolean isSimple();

    /**
     * Determines if this {@link IOpenClass} object represents an array class.
     *
     * @return <code>true</code> if this class represents an array class; <code>false</code> otherwise.
     */
    boolean isArray();

    /**
     * Returns the <code>IOpenClass</code> representing the component type of an array. If this class does not represent
     * an array class this method returns null.
     *
     * @return the <code>IOpenClass</code> representing the component type of this class if this class is an array
     * @see {@link IOpenClass#isArray()}
     */
    IOpenClass getComponentClass();

    Collection<IOpenMethod> getMethods();

    /**
     * Returns public methods declared in this class.
     *
     * @return list of methods declared in this class.
     */
    Collection<IOpenMethod> getDeclaredMethods();

    Object newInstance(IRuntimeEnv env);

    Object nullObject();

    /**
     * We do not have a limitation on number of superclasses. This feature is not fully supported yet
     */
    Collection<IOpenClass> superClasses();

    /**
     * Add new type to internal types list. If the type with the same name already exists exception will be thrown.
     *
     * @param type IOpenClass instance
     * @throws Exception if an error had occurred.
     */
    // IOpenClass keeps its method signatures, as DEV/AGENTS.md requires for the type system interfaces.
    @SuppressWarnings("java:S112")
    void addType(IOpenClass type) throws Exception;

    IOpenClass findType(String name);

    /**
     * Return the whole map of internal types. Where the key is namespace of the type, the value is {@link IOpenClass}.
     *
     * @return map of internal types
     */
    Collection<IOpenClass> getTypes();

    IOpenClass getArrayType(int dim);

    boolean isInterface();

    IOpenField getStaticField(String name);

    IOpenField getStaticField(String name, boolean strictMatch);

    Collection<IOpenField> getStaticFields();

    IOpenClass toStaticClass();

    boolean isStatic();
}
