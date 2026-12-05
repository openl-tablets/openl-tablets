package org.openl.gen.groovy;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;

import lombok.Getter;

import org.openl.gen.AnnotationDescription;

public class SimpleGroovyScriptGenerator {

    private final String packageName;
    @Getter
    private final String simpleClassName;

    public SimpleGroovyScriptGenerator(String beanFullName) {
        int lastDot = beanFullName.lastIndexOf(".");
        String[] dividedName = {beanFullName.substring(0, lastDot), beanFullName.substring(lastDot + 1)};
        this.packageName = dividedName[0];
        this.simpleClassName = dividedName[1];
    }

    public String scriptText() {
        var nl = GroovyMethodWriter.LINE_SEPARATOR;
        return "package " + packageName + nl + nl + generateImports() + generateJAXBAnnotations()
                + generateClassDescription() + " {" + nl + nl + generateExtraMethods() + "}";
    }

    protected String generateJAXBAnnotations() {
        StringBuilder result = new StringBuilder();
        var namespace = "http://" + String.join(".", Arrays.asList(packageName.split("\\.")).reversed());

        AnnotationDescription xmlRootElemDescription = new AnnotationDescription(XmlRootElement.class,
                new AnnotationDescription.AnnotationProperty[]{
                        new AnnotationDescription.AnnotationProperty("namespace", namespace),
                        new AnnotationDescription.AnnotationProperty("name", simpleClassName)});

        result.append(
                AnnotationTransformationHelper.transformAnnotation(xmlRootElemDescription, null, getDefaultImports()));
        result.append(GroovyMethodWriter.LINE_SEPARATOR);

        AnnotationDescription xmlAccessorType = new AnnotationDescription(XmlAccessorType.class,
                new AnnotationDescription.AnnotationProperty[]{
                        new AnnotationDescription.AnnotationProperty("value", XmlAccessType.FIELD)});

        result.append(AnnotationTransformationHelper.transformAnnotation(xmlAccessorType, null, getDefaultImports()));
        result.append(GroovyMethodWriter.LINE_SEPARATOR);

        AnnotationDescription xmlType = new AnnotationDescription(XmlType.class,
                new AnnotationDescription.AnnotationProperty[]{
                        new AnnotationDescription.AnnotationProperty("namespace", namespace),
                        new AnnotationDescription.AnnotationProperty("name", simpleClassName)});

        result.append(AnnotationTransformationHelper.transformAnnotation(xmlType, null, getDefaultImports()));
        result.append(GroovyMethodWriter.LINE_SEPARATOR);
        return result.toString();
    }

    protected String generateExtraMethods() {
        return "";
    }

    protected String[] getDefaultInterfaces() {
        return new String[]{Serializable.class.getName()};
    }

    protected Set<String> getDefaultImports() {
        return new HashSet<>(Arrays.asList(Method.class.getName(),
                XmlAccessorType.class.getName(),
                XmlAccessType.class.getName(),
                XmlType.class.getName(),
                XmlRootElement.class.getName()));
    }

    protected String generateClassDescription() {
        return "class " + getSimpleClassName();
    }

    protected String generateImports() {
        return "";
    }

}
