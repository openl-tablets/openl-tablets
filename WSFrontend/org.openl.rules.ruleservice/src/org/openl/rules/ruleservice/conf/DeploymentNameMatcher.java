package org.openl.rules.ruleservice.conf;

import java.util.Arrays;
import java.util.StringJoiner;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

/**
 * The matcher provides ability to split deployments between several applications by deployment name
 *
 * @author Vladyslav Pikus
 * @since 5.21.4
 */
@Slf4j
final class DeploymentNameMatcher {

    private static final Pattern WILDCARD_REDUNDANT_OCCUR = Pattern.compile("\\*{2,}");
    public static final DeploymentNameMatcher DEFAULT = new DeploymentNameMatcher(null);

    private final Pattern pattern;

    public DeploymentNameMatcher(String source) {
        if (source == null) {
            this.pattern = null;
        } else {
            this.pattern = compilePattern(source);
        }
    }

    /**
     * Compiles RegEx pattern from string
     * <p>
     * Examples:
     *
     * <pre>
     *  compilePattern("") = null
     *  compilePattern("*") = null
     *  compilePattern("foo") = foo
     *  compilePattern("foo-*") = \Qfoo-\E.*
     *  compilePattern("*-foo-*") = .*\Q-foo-\E.*
     *  compilePattern("foo, bar-*") = (\Qfoo\E)|(\Qbar-\E.*)
     *  compilePattern("foo, *") = null
     *  compilePattern("foo-**") = null
     * </pre>
     *
     * @param source name patterns with coma separator
     * @return compiled RegEx pattern, {@code null} if any name matches: the source is empty, has a single wildcard
     *         among its patterns or does not contain valid patterns
     */
    private static Pattern compilePattern(String source) {
        var regex = new StringJoiner("|");
        for (String namePattern : source.split(",")) {
            var name = namePattern.trim();
            if ("*".equals(name)) {
                return null;
            }
            if (WILDCARD_REDUNDANT_OCCUR.matcher(name).find()) {
                log.warn("Rule name pattern '{}' cannot have more than one wildcard letter in a row", name);
            } else if (!name.isEmpty()) {
                regex.add(Arrays.stream(name.split("\\*", -1))
                        .map(Pattern::quote)
                        .collect(Collectors.joining(".*", "(", ")")));
            }
        }
        return regex.length() > 0 ? Pattern.compile(regex.toString()) : null;
    }

    public boolean hasMatches(String deploymentName) {
        return pattern == null || pattern.matcher(deploymentName).matches();
    }

}
