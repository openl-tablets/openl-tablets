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

    /**
     * Makes a Java identifier of a text. Whitespaces in a row become one underscore, the other characters that an
     * identifier cannot hold are dropped, and an underscore is put before a keyword or a wrong first character.
     */
    public static String toJavaIdentifier(String s) {
        if (s == null) {
            return null;
        }
        if (!s.isEmpty()) {
            var sb = new StringBuilder(s.length());
            var afterSpace = false;
            for (var i = 0; i < s.length(); i++) {
                var c = s.charAt(i);
                var space = c == ' ' || c >= '\t' && c <= '\r';
                if (space ? !afterSpace : Character.isJavaIdentifierPart(c)) {
                    sb.append(space ? '_' : c); // Whitespaces in a row become one underscore
                }
                afterSpace = space;
            }
            s = sb.toString();
            if (isJavaKeyword(s) || (!s.isEmpty() && !Character.isJavaIdentifierStart(s.charAt(0)))) {
                s = "_" + s;
            }
        }
        return s;
    }
}
