package org.openl.gen;

/**
 * Set of utilities used for the byte code generation
 *
 * @author Yury Molchan
 */
public final class ByteCodeUtils {

    private ByteCodeUtils() {
        // Utility class
    }

    /**
     * Creates a namespace string for the XML Bind annotations.
     */
    public static String getNamespace(String beanNameWithPackage) {
        String[] parts = beanNameWithPackage.split("/");
        StringBuilder builder = new StringBuilder("http://");
        for (int i = parts.length - 2; i >= 0; i--) {
            builder.append(parts[i]);
            if (i != 0) {
                builder.append('.');
            }
        }
        return builder.toString();
    }

    /**
     * Converts a Java type name to the JVM type descriptor.
     *
     * @see org.objectweb.asm.Type
     */
    public static String toTypeDescriptor(String typeName) {
        return switch (typeName) {
            case "byte" -> "B";
            case "short" -> "S";
            case "int" -> "I";
            case "long" -> "J";
            case "float" -> "F";
            case "double" -> "D";
            case "boolean" -> "Z";
            case "char" -> "C";
            case "void" -> "V";
            default -> toReferenceTypeDescriptor(typeName);
        };
    }

    private static String toReferenceTypeDescriptor(String typeName) {
        if (typeName.endsWith("[]")) {
            // Canonical name like int[][]
            var pos = typeName.indexOf('[');
            return "[".repeat((typeName.length() - pos) / 2) + toTypeDescriptor(typeName.substring(0, pos));
        }
        // A base name like java.lang.Object, or a descriptor of an array like [Ljava.lang.Object;
        var internal = typeName.charAt(0) == '[' ? typeName : 'L' + typeName + ';';
        return internal.replace('.', '/');
    }
}
