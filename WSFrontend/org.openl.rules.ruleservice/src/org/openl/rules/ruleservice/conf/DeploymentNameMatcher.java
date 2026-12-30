package org.openl.rules.ruleservice.conf;

import java.util.ArrayList;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.util.WildcardMatcher;

/**
 * Selects deployments by a comma-separated list of names with optional wildcards.
 * An empty list, a standalone star or a list without valid patterns selects all deployments.
 *
 * @author Vladyslav Pikus
 * @since 5.21.4
 */
@Slf4j
@NullMarked
final class DeploymentNameMatcher {

    static final DeploymentNameMatcher DEFAULT = new DeploymentNameMatcher(null);

    private final List<String[]> patterns;

    DeploymentNameMatcher(@Nullable String source) {
        patterns = source == null ? List.of() : compilePatterns(source);
    }

    private static List<String[]> compilePatterns(String source) {
        var patterns = new ArrayList<String[]>();
        for (String part : source.split(",")) {
            var name = part.trim();
            if ("*".equals(name)) {
                return List.of();
            }
            if (name.contains("**")) {
                log.warn("Rule name pattern '{}' cannot have more than one wildcard letter in a row", name);
            } else if (!name.isEmpty()) {
                patterns.add(name.split("\\*", -1));
            }
        }
        return patterns;
    }

    boolean hasMatches(String deploymentName) {
        return patterns.isEmpty() || patterns.stream().anyMatch(parts -> matches(parts, deploymentName));
    }

    private static boolean matches(String[] parts, String name) {
        if (parts.length == 1) {
            return name.equals(parts[0]);
        }
        var end = parts[parts.length - 1];
        int last = name.length() - end.length();
        if (!name.endsWith(end) || !name.startsWith(parts[0])) {
            return false;
        }

        var matches = new @Nullable Boolean[last + 1];
        matches[last] = true;
        for (int i = parts.length - 2; i >= 0; i--) {
            var literal = parts[i];
            if (last < literal.length()) {
                return false;
            }
            WildcardMatcher.star(name, last, matches, matches, DeploymentNameMatcher::isWildcardCharacter);
            WildcardMatcher.literal(name, last, matches, matches, literal);
            last -= literal.length();
        }
        return matches[0] != null;
    }

    private static boolean isWildcardCharacter(int ch) {
        // Preserve the line terminators excluded by the Java regex dot.
        return "\n\r\u0085\u2028\u2029".indexOf(ch) < 0;
    }
}
