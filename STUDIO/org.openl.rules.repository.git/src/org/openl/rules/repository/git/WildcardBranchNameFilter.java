package org.openl.rules.repository.git;

import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.openl.util.StringUtils;

/**
 * Wildcard branch name filter.
 *
 * <table class="striped" style="text-align:left; margin-left:2em">
 * <caption style="display:none">Pattern Language</caption> <thead>
 * <tr>
 * <th scope="col">Example
 * <th scope="col">Description
 * </tr>
 * </thead> <tbody>
 * <tr>
 * <th scope="row">{@code *}</th>
 * <td>Matches simple branch names like {@code master}, {@code release-21.10}. If a branch name has a path separator, it
 * will be skipped</td>
 * </tr>
 * <tr>
 * <th scope="row">{@code **}</th>
 * <td>Matches all branches</td>
 * </tr>
 * <tr>
 * <th scope="row">{@code *.*}</th>
 * <td>Matches simple branches containing a dot</td>
 * </tr>
 * <tr>
 * <th scope="row">{@code *.{10,11}}</th>
 * <td>Matches branch ending with {@code .10} or {@code .11}</td>
 * </tr>
 * <tr>
 * <th scope="row">{@code foo.?}</th>
 * <td>Matches branch name starting with {@code foo.} and a single character after dot</td>
 * </tr>
 * <tr>
 * <th scope="row"><code>&#47;releases&#47;*</code>
 * <td>Matches <code>&#47;releases&#47;21.10</code> on UNIX platforms</td>
 * </tr>
 * </tbody>
 * </table>
 *
 * @author Vladyslav Pikus
 * @since 5.25.0
 */
final class WildcardBranchNameFilter implements Predicate<String> {

    static final Predicate<String> NO_MATCH = branch -> false;

    private final List<PathMatcher> matchers;

    /**
     * @param patterns branch name pattern list
     * @see FileSystem#getPathMatcher(String)
     */
    WildcardBranchNameFilter(String... patterns) {
        Objects.requireNonNull(patterns, "Branch name pattern list cannot be null.");
        final FileSystem fs = FileSystems.getDefault();
        matchers = Stream.of(patterns)
                .map(pattern -> fs.getPathMatcher("glob:" + pattern))
                .toList();
        if (matchers.isEmpty()) {
            throw new IllegalArgumentException("Branch name pattern list cannot be empty.");
        }
    }

    static Predicate<String> create(String... patterns) {
        if (patterns == null) {
            return NO_MATCH;
        }
        var filtered = Stream.of(patterns)
                .filter(StringUtils::isNotBlank)
                .map(String::trim)
                .toArray(String[]::new);
        if (filtered.length == 0) {
            return NO_MATCH;
        }
        return new WildcardBranchNameFilter(filtered);
    }

    /**
     * Tells whether the branch name matches a pattern.
     *
     * <p>A name the platform cannot read as a path, such as one with {@code <} or {@code |} on Windows, matches no
     * pattern.
     */
    @Override
    public boolean test(String branch) {
        Path p;
        try {
            p = Path.of(branch);
        } catch (InvalidPathException e) {
            return false;
        }
        return matchers.stream().anyMatch(matcher -> matcher.matches(p));
    }

}
