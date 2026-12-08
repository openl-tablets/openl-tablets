package org.openl.util;

import java.util.Set;

public final class JavaKeywordUtils {

    private JavaKeywordUtils() {
        // Utility class
    }

    private static final Set<String> JAVA_KEYWORDS = Set.of(
            "abstract", "continue", "for", "new", "switch", "assert", "default", "goto", "package", "synchronized",
            "boolean", "do", "if", "private", "this", "break", "double", "implements", "protected", "throw", "byte",
            "else", "import", "public", "throws", "case", "enum", "instanceof", "return", "transient", "catch",
            "extends", "int", "short", "try", "char", "final", "interface", "static", "void", "class", "finally",
            "long", "strictfp", "volatile", "const", "float", "native", "while");

    public static boolean isJavaKeyword(String s) {
        return s != null && JAVA_KEYWORDS.contains(s);
    }

    public static String toJavaIdentifier(String s) {
        if (s == null) {
            return null;
        }
        if (!s.isEmpty()) {
            s = s.replaceAll("\\s+", "_"); // Replace whitespaces
            var sb = new StringBuilder();
            for (var i = 0; i < s.length(); i++) {
                if (Character.isJavaIdentifierPart(s.charAt(i))) {
                    sb.append(s.charAt(i));
                }
            }
            s = sb.toString();
            if (isJavaKeyword(s) || (!s.isEmpty() && !Character.isJavaIdentifierStart(s.charAt(0)))) {
                s = "_" + s;
            }
        }
        return s;
    }
}
