package org.openl.rules.fuzzy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.regex.Pattern;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;

public final class OpenLFuzzyUtils {

    private static final Set<String> TOKENS_STRONG_MATCH = Set.of("at", "on", "for", "to", "with", "of", "by", "from");

    /** The place before an upper-case letter, a digit or a separator, where a name is cut into words. */
    private static final Pattern WORD_BOUNDARY = Pattern.compile("(?<=.)(?=[\\p{Lu}\\d\\s_.,;-])");
    private static final Pattern UPPER_CASE = Pattern.compile("\\p{Lu}+");
    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private static final double ACCEPTABLE_SIMILARITY_VALUE = 0.86d;
    private static final int DEEP_LEVEL = 5;

    private static final ThreadLocal<Map<IOpenClass, Map<String, Map<Token, IOpenField[][]>>>> openClassRecursivelyCacheForWritableFields = ThreadLocal
            .withInitial(HashMap::new);

    private static final ThreadLocal<Map<IOpenClass, Map<String, Map<Token, IOpenField[][]>>>> openClassRecursivelyCacheForReadableFields = ThreadLocal
            .withInitial(HashMap::new);

    private OpenLFuzzyUtils() {
    }

    public static void clearCaches() {
        openClassRecursivelyCacheForReadableFields.remove();
        openClassRecursivelyCacheForWritableFields.remove();
    }

    public static Map<Token, IOpenField[][]> tokensMapToOpenClassWritableFieldsRecursively(IOpenClass openClass,
                                                                                           String tokenPrefix,
                                                                                           int startLevel) {
        return tokensMapToOpenClassFieldsRecursively(openClass, tokenPrefix, startLevel, true);
    }

    public static Map<Token, IOpenField[][]> tokensMapToOpenClassReadableFieldsRecursively(IOpenClass openClass,
                                                                                           String tokenPrefix,
                                                                                           int startLevel) {
        return tokensMapToOpenClassFieldsRecursively(openClass, tokenPrefix, startLevel, false);
    }

    private static Map<Token, IOpenField[][]> tokensMapToOpenClassFieldsRecursively(IOpenClass openClass,
                                                                                    String tokenPrefix,
                                                                                    int startLevel,
                                                                                    boolean writable) {
        Map<IOpenClass, Map<String, Map<Token, IOpenField[][]>>> cache;
        if (writable) {
            cache = openClassRecursivelyCacheForWritableFields.get();
        } else {
            cache = openClassRecursivelyCacheForReadableFields.get();
        }
        var cache1 = cache.computeIfAbsent(openClass, e -> new HashMap<>());
        final String tokenizedPrefix = toTokenString(tokenPrefix);
        Map<Token, IOpenField[][]> ret = cache1.get(tokenizedPrefix);
        if (ret == null) {
            Map<Token, LinkedList<LinkedList<IOpenField>>> map;
            if (StringUtils.isBlank(tokenPrefix)) {
                map = buildTokensMapToOpenClassFieldsRecursively(openClass, startLevel, writable);
            } else {
                map = buildTokensMapToOpenClassFieldsRecursively(openClass, startLevel, writable);
                var updatedMap = new HashMap<>(map);
                for (Entry<Token, LinkedList<LinkedList<IOpenField>>> entry : map.entrySet()) {
                    var updatedToken = new Token(toTokenString(tokenizedPrefix + " " + entry.getKey().getValue()),
                            entry.getKey().getDistance());
                    updatedMap.put(updatedToken, entry.getValue());
                }
                map = updatedMap;
            }

            ret = toFieldArrays(map);
            cache1.put(tokenizedPrefix, Collections.unmodifiableMap(ret));
        }
        return ret;
    }

    @SuppressWarnings("unchecked")
    private static Map<Token, IOpenField[][]> toFieldArrays(Map<Token, LinkedList<LinkedList<IOpenField>>> map) {
        var tmp = new HashMap<Token, LinkedList<IOpenField>[]>();
        for (Entry<Token, LinkedList<LinkedList<IOpenField>>> entry : map.entrySet()) {
            tmp.put(entry.getKey(), entry.getValue().toArray(new LinkedList[]{}));
        }

        var ret = new HashMap<Token, IOpenField[][]>();
        for (Entry<Token, LinkedList<IOpenField>[]> entry : tmp.entrySet()) {
            IOpenField[][] m = new IOpenField[entry.getValue().length][];
            var i = 0;
            for (LinkedList<IOpenField> x : entry.getValue()) {
                m[i] = x.toArray(new IOpenField[]{});
                i++;
            }
            ret.put(entry.getKey(), m);
        }
        return ret;
    }

    private static Map<Token, LinkedList<LinkedList<IOpenField>>> buildTokensMapToOpenClassFieldsRecursively(
            IOpenClass openClass,
            int deepLevel,
            boolean writable) {
        if (deepLevel >= DEEP_LEVEL) {
            return Map.of();
        }
        var ret = new HashMap<Token, LinkedList<LinkedList<IOpenField>>>();
        if (!openClass.isSimple()) {
            for (IOpenField field : openClass.getFields()) {
                if (!field.isStatic() && !field.isConst() && (writable ? field.isWritable() : field.isReadable())) {
                    addFieldTokens(ret, field, deepLevel, writable);
                }
            }
        }
        return ret;
    }

    /**
     * Adds the token of the field and the tokens of the fields nested in its type, each with the path of fields
     * leading to it.
     */
    private static void addFieldTokens(Map<Token, LinkedList<LinkedList<IOpenField>>> ret,
                                       IOpenField field,
                                       int deepLevel,
                                       boolean writable) {
        var fieldName = field.getName();
        String t = OpenLFuzzyUtils.toTokenString(phoneticFix(fieldName));
        var fields = new LinkedList<IOpenField>();
        fields.add(field);
        addTokenFields(ret, t, deepLevel, fields);

        var type = field.getType();
        if (!type.isSimple() && !type.isArray()) {
            var map = buildTokensMapToOpenClassFieldsRecursively(
                    type,
                    deepLevel + 1,
                    writable);
            for (Entry<Token, LinkedList<LinkedList<IOpenField>>> entry : map.entrySet()) {
                if (!entry.getValue().isEmpty()) {
                    var k = new Token(t + " " + entry.getKey().getValue(),
                            entry.getKey().getDistance() + 1);
                    var v = ret.computeIfAbsent(k,
                            e -> new LinkedList<>());
                    addWithParentField(v, entry.getValue(), field);
                    v = ret.computeIfAbsent(entry.getKey(), e -> new LinkedList<>());
                    addWithParentField(v, entry.getValue(), field);
                }
            }
        }
    }

    /**
     * Adds the path of fields to the token of the given value and level, adding the token when there is none yet.
     */
    private static void addTokenFields(Map<Token, LinkedList<LinkedList<IOpenField>>> ret,
                                       String t,
                                       int deepLevel,
                                       LinkedList<IOpenField> fields) {
        ret.computeIfAbsent(new Token(t, deepLevel), e -> new LinkedList<>()).add(fields);
    }

    /**
     * Adds a copy of each path of fields with the parent field put first.
     */
    private static void addWithParentField(LinkedList<LinkedList<IOpenField>> v,
                                           LinkedList<LinkedList<IOpenField>> paths,
                                           IOpenField field) {
        for (LinkedList<IOpenField> y : paths) {
            var y1 = new LinkedList<>(y);
            y1.addFirst(field);
            v.add(y1);
        }
    }

    public static String phoneticFix(String value) {
        if (value.length() > 1 && Character.isLowerCase(value.charAt(0)) && Character.isUpperCase(value.charAt(1))) {
            value = Character.toUpperCase(value.charAt(0)) + value.substring(1);
        }
        return value;
    }

    private static String[] concatTokens(String[] tokens, Pattern pattern) {
        var t = new ArrayList<String>();
        var sbBuilder = new StringBuilder();
        var g = false;
        for (String s : tokens) {
            if (s.length() == 1 && pattern.matcher(s).matches()) {
                g = true;
                sbBuilder.append(s);
            } else {
                if (g) {
                    t.add(sbBuilder.toString());
                    g = false;
                    sbBuilder = new StringBuilder();
                }
                t.add(s);
            }
        }
        if (g) {
            t.add(sbBuilder.toString());
        }
        return t.toArray(new String[]{});
    }

    private static String[] cleanUpTokens(String[] tokens) {
        var t = new ArrayList<String>();
        for (String token : tokens) {
            var s = token.trim().toLowerCase(Locale.ROOT);
            if (s.isEmpty()) {
                continue;
            }
            var sb = new StringBuilder();
            for (var i = 0; i < s.length(); i++) {
                if (Character.isLetterOrDigit(s.charAt(i))) {
                    sb.append(s.charAt(i));
                }
            }
            if (!sb.isEmpty()) {
                t.add(sb.toString());
            }
        }
        return t.toArray(new String[]{});
    }

    public static String toTokenString(String source) {
        if (source == null) {
            return StringUtils.EMPTY;
        }
        if (isTokenString(source)) {
            return source;
        }
        var tokens = WORD_BOUNDARY.split(source);

        tokens = concatTokens(tokens, UPPER_CASE);
        tokens = concatTokens(tokens, DIGITS);
        tokens = cleanUpTokens(tokens);

        var sb = new StringBuilder();
        var f = false;
        for (String s : tokens) {
            if (!f) {
                f = true;
            } else {
                sb.append(' ');
            }
            sb.append(s);
        }
        return sb.toString();
    }

    /**
     * Whether the text is a token string already: words of small Latin letters or of digits with one space between
     * them, where a word may start with one digit. Token strings are joined and tokenized again for every field.
     */
    private static boolean isTokenString(String text) {
        var word = 0;
        var letters = false;
        for (var i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            if (c == ' ') {
                if (i == word) {
                    return false;
                }
                word = i + 1;
                letters = false;
            } else if (c >= '0' && c <= '9') {
                if (letters) {
                    // A digit after letters starts the next word
                    return false;
                }
            } else if (c < 'a' || c > 'z' || !letters && i > word + 1) {
                // The last of several digits goes to the word of the letters after it: '12a' is '1 2a'
                return false;
            } else {
                letters = true;
            }
        }
        return word < text.length();
    }

    // Matching (graph theory) in bigraph
    // Ford–Fulkerson algorithm
    public static List<Pair<Integer, Integer>> findMaximumMatching(List<Pair<Integer, Integer>> edges) {
        if (edges.size() < 2) {
            // Most tokens share no word with a title or one
            return edges;
        }
        var n1 = 0;
        var n2 = 0;
        // Find vertex numbers
        for (Pair<Integer, Integer> e : edges) {
            if (e.getLeft() > n1) {
                n1 = e.getLeft();
            }
            if (e.getRight() > n2) {
                n2 = e.getRight();
            }
        }
        n1++;
        n2++;
        var n = n1 + n2 + 2;
        var s = n1 + n2;
        var t = n1 + n2 + 1;
        int[][] edgesMatrix = new int[n][n];
        // Build graph
        for (var i = 0; i < n1; i++) {
            edgesMatrix[s][i] = 1;
        }
        for (var i = n1; i < n1 + n2; i++) {
            edgesMatrix[i][t] = 1;
        }
        for (Pair<Integer, Integer> e : edges) {
            edgesMatrix[e.getLeft()][n1 + e.getRight()] = 1;
        }
        while (true) {
            int[] m = new int[n];
            Arrays.fill(m, -1);
            m[s] = 0;
            int[] d = new int[n];
            Arrays.fill(d, Integer.MAX_VALUE);
            d[s] = 0;
            // Deijstra to find a path
            findShortestPaths(edgesMatrix, n, m, d);
            if (d[t] == Integer.MAX_VALUE || d[t] == 0) {
                break;
            }
            var j = t;
            while (j != s) {
                edgesMatrix[m[j]][j] -= 1;
                edgesMatrix[j][m[j]] += 1;
                j = m[j];
            }
        }
        return collectMatching(edgesMatrix, n1, n2);
    }

    /**
     * Finds the shortest paths from the source vertex: fills the distances {@code d} to the vertices and the previous
     * vertex {@code m} of each path.
     */
    private static void findShortestPaths(int[][] edgesMatrix, int n, int[] m, int[] d) {
        boolean[] f = new boolean[n];
        Arrays.fill(f, true);
        for (var i = 0; i < n; i++) {
            var k = findNearestVertex(f, d, n);
            if (k < 0) {
                break;
            }
            f[k] = false;
            for (var j = 0; j < n; j++) {
                if (edgesMatrix[k][j] > 0 && (d[k] != Integer.MAX_VALUE && d[k] + edgesMatrix[k][j] < d[j])) {
                    d[j] = d[k] + edgesMatrix[k][j];
                    m[j] = k;
                }
            }
        }
    }

    /**
     * Returns the vertex not visited yet with the smallest distance, or -1 when no such vertex is reachable.
     */
    private static int findNearestVertex(boolean[] f, int[] d, int n) {
        var k = -1;
        var min = Integer.MAX_VALUE;
        for (var j = 0; j < n; j++) {
            if (f[j] && d[j] < min) {
                min = d[j];
                k = j;
            }
        }
        return k;
    }

    private static List<Pair<Integer, Integer>> collectMatching(int[][] edgesMatrix, int n1, int n2) {
        var ret = new ArrayList<Pair<Integer, Integer>>();
        for (var i = 0; i < n1; i++) {
            for (var j = n1; j < n1 + n2; j++) {
                if (edgesMatrix[j][i] > 0) {
                    ret.add(Pair.of(i, j - n1));
                }
            }
        }
        return ret;
    }

    public static List<FuzzyResult> fuzzyExtract(String source, Token[] tokens, boolean ignoreDistances) {
        source = toTokenString(source);

        var sourceTokens = source.split(" ");

        String[][] tokensList = new String[tokens.length][];
        for (var i = 0; i < tokens.length; i++) {
            tokensList[i] = tokens[i].words();
        }

        var similarities = similaritiesOf(sourceTokens, tokensList);

        var buildBySimilarity = buildByHighestSimilarity(similarities, sourceTokens, tokens, tokensList);
        var maxMatchedTokens = buildBySimilarity.getMaxMatchedTokens();

        List<Pair<String, String>> similarity = buildBySimilarity.getSimilarity();
        var f = buildBySimilarity.getF();

        if (maxMatchedTokens == 0) {
            return List.of();
        }

        var missedTokensMin = Integer.MAX_VALUE;
        var minDistance = Integer.MAX_VALUE;
        for (var i = 0; i < tokensList.length; i++) {
            if (f[i] == maxMatchedTokens) {
                missedTokensMin = Math.min(missedTokensMin, tokensList[i].length - f[i]);
                minDistance = Math.min(minDistance, tokens[i].getDistance());
            }
        }

        var ret = new ArrayList<Token>();
        var closestTokens = new ClosestTokens(ret);
        for (var i = 0; i < tokensList.length; i++) {
            if (f[i] == maxMatchedTokens && tokensList[i].length - f[i] == missedTokensMin && (ignoreDistances || tokens[i]
                    .getDistance() == minDistance)) {
                var pair = similarity.get(i);
                if (!ignoreDistances) {
                    closestTokens.add(tokens[i], pair);
                } else {
                    ret.add(tokens[i]);
                }
            }
        }
        var missedTokensMin1 = missedTokensMin;
        var acceptableSimilarity = buildBySimilarity.getAcceptableSimilarity();
        return ret.stream()
                .map(e -> new FuzzyResult(e,
                        maxMatchedTokens,
                        missedTokensMin1,
                        sourceTokens.length - maxMatchedTokens,
                        acceptableSimilarity))
                .toList();
    }

    /** The similarities of one word of a token to each word of the source. */
    private static final class WordSimilarities {
        private final double[] toSource;
        /** The highest of them: most words are similar to none, and it tells so without looking at each. */
        private final double best;

        private WordSimilarities(double[] toSource) {
            this.toSource = toSource;
            this.best = Arrays.stream(toSource).max().orElse(0d);
        }
    }

    /** The similarities of each word of each token. The tokens share most of their words, and their similarities. */
    private static WordSimilarities[][] similaritiesOf(String[] sourceTokens, String[][] tokensList) {
        boolean[] sm = new boolean[sourceTokens.length];
        for (var k = 0; k < sourceTokens.length; k++) {
            sm[k] = TOKENS_STRONG_MATCH.contains(sourceTokens[k]);
        }
        var similaritiesOfWords = new HashMap<String, WordSimilarities>();
        var similarities = new WordSimilarities[tokensList.length][];
        for (var i = 0; i < tokensList.length; i++) {
            var tokenWords = tokensList[i];
            similarities[i] = new WordSimilarities[tokenWords.length];
            for (var q = 0; q < tokenWords.length; q++) {
                similarities[i][q] = similaritiesOfWords.computeIfAbsent(tokenWords[q],
                        word -> new WordSimilarities(getSimilarities(sourceTokens, sm, word)));
            }
        }
        return similarities;
    }

    /**
     * Returns the similarity of each source token to the word of a token. A strong match word is similar only when it
     * is equal.
     */
    private static double[] getSimilarities(String[] sourceTokens, boolean[] strongMatch, String tokenWord) {
        var strongMatchWord = TOKENS_STRONG_MATCH.contains(tokenWord);
        var similarities = new double[sourceTokens.length];
        for (var k = 0; k < sourceTokens.length; k++) {
            if (strongMatch[k] || strongMatchWord) {
                similarities[k] = sourceTokens[k].equals(tokenWord) ? 1.0d : 0d;
            } else {
                similarities[k] = StringUtils.getJaroWinklerDistance(sourceTokens[k], tokenWord);
            }
        }
        return similarities;
    }

    /**
     * Matches the tokens at the highest similarity that still matches as many words as the acceptable similarity
     * does.
     */
    private static BuildBySimilarity buildByHighestSimilarity(WordSimilarities[][] similarities,
                                                              String[] sourceTokens,
                                                              Token[] tokens,
                                                              String[][] tokensList) {
        var buildBySimilarity1 = new BuildBySimilarity(similarities, 1.0d, sourceTokens, tokens, tokensList)
                .invoke();
        var buildBySimilarity = new BuildBySimilarity(similarities,
                ACCEPTABLE_SIMILARITY_VALUE,
                sourceTokens,
                tokens,
                tokensList).invoke();
        var maxMatchedTokens = buildBySimilarity.getMaxMatchedTokens();
        if (buildBySimilarity1.getMaxMatchedTokens() == buildBySimilarity.getMaxMatchedTokens()) {
            buildBySimilarity = buildBySimilarity1;
        } else {
            var a = ACCEPTABLE_SIMILARITY_VALUE;
            var b = 1.0d;
            while (b - a > 1e-4) {
                var p = (a + b) / 2;
                var pSimilarity = new BuildBySimilarity(similarities, p, sourceTokens, tokens, tokensList)
                        .invoke();
                if (pSimilarity.maxMatchedTokens == maxMatchedTokens) {
                    a = p;
                    buildBySimilarity = pSimilarity;
                } else {
                    b = p;
                }
            }
        }
        return buildBySimilarity;
    }

    /**
     * Keeps the tokens whose matched words are the closest to the matched source words: the highest fuzzy score
     * first, then the smallest Levenshtein distance. Equally close tokens are all kept.
     */
    @RequiredArgsConstructor
    private static final class ClosestTokens {
        private final List<Token> tokens;
        private int best;
        private int bestL = Integer.MAX_VALUE;

        private void add(Token token, Pair<String, String> pair) {
            var d = StringUtils.getFuzzyDistance(pair.getRight(), pair.getLeft(), Locale.ENGLISH);
            if (d > best) {
                best = d;
                bestL = StringUtils.getLevenshteinDistance(pair.getRight(), pair.getLeft());
                tokens.clear();
                tokens.add(token);
            } else {
                if (d == best) {
                    var l = StringUtils.getLevenshteinDistance(pair.getRight(), pair.getLeft());
                    if (l < bestL) {
                        bestL = l;
                        tokens.clear();
                        tokens.add(token);
                    } else {
                        if (l == bestL) {
                            tokens.add(token);
                        }
                    }
                }
            }
        }
    }

    @RequiredArgsConstructor
    public static final class FuzzyResult {
        /**
         * Orders the results from the best match to the worst one.
         * <p>
         * A better match finds more tokens, then misses fewer tokens, then has a smaller distance, then leaves fewer
         * tokens unmatched and then has a higher acceptable similarity.
         */
        public static final Comparator<FuzzyResult> BEST_FIRST = Comparator
                .comparingInt(FuzzyResult::getFoundTokensCount)
                .reversed()
                .thenComparingInt(FuzzyResult::getMissedTokensCount)
                .thenComparingInt(result -> result.getToken().getDistance())
                .thenComparingInt(FuzzyResult::getUnmatchedTokensCount)
                .thenComparing(Comparator.comparingDouble(FuzzyResult::getAcceptableSimilarity).reversed());

        @Getter
        final Token token;
        @Getter
        final int foundTokensCount;
        @Getter
        final int missedTokensCount;
        @Getter
        final int unmatchedTokensCount;
        @Getter
        final double acceptableSimilarity;
    }

    private static class BuildBySimilarity {
        private static final Pair<String, String> NOTHING_SIMILAR = Pair.of("", "");

        private final String[] sourceTokens;
        private final String[][] tokensList;
        @Getter
        private List<Pair<String, String>> similarity;
        @Getter
        private int maxMatchedTokens;
        @Getter
        private int[] f;
        @Getter
        private final double acceptableSimilarity;
        private final Token[] tokens;
        private final WordSimilarities[][] similarities;

        public BuildBySimilarity(WordSimilarities[][] similarities,
                                 double acceptableSimilarity,
                                 String[] sourceTokens,
                                 Token[] tokens,
                                 String[]... tokensList) {
            this.sourceTokens = sourceTokens;
            this.tokens = tokens;
            this.tokensList = tokensList;
            this.acceptableSimilarity = acceptableSimilarity;
            this.similarities = similarities;
        }

        public BuildBySimilarity invoke() {
            similarity = new ArrayList<>();
            maxMatchedTokens = 0;
            f = new int[tokensList.length];
            for (var i = 0; i < tokensList.length; i++) {
                if (!hasSimilarWord(i)) {
                    similarity.add(NOTHING_SIMILAR);
                    continue;
                }
                var c = 0;
                var source1 = new ArrayList<String>();
                var target1 = new ArrayList<String>();
                var edges = findSimilarWords(i);
                var maximumMatching = findMaximumMatching(edges);
                for (Pair<Integer, Integer> pair : maximumMatching) {
                    source1.add(sourceTokens[pair.getLeft()]);
                    target1.add(tokensList[i][pair.getRight()]);
                    c++;
                }
                if (c >= tokens[i].getMinMatchedTokens()) {
                    if (maxMatchedTokens < c) {
                        maxMatchedTokens = c;
                    }
                    f[i] = c;

                    source1.sort(Comparator.naturalOrder());
                    target1.sort(Comparator.naturalOrder());
                } else {
                    f[i] = 0;
                    source1.clear();
                    target1.clear();
                }
                similarity
                        .add(Pair.of(String.join(StringUtils.SPACE, source1), String.join(StringUtils.SPACE, target1)));
            }
            return this;
        }

        private boolean hasSimilarWord(int i) {
            for (var word : similarities[i]) {
                if (word.best >= acceptableSimilarity) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Returns the pairs of a source word and a word of the token that are similar enough.
         */
        private List<Pair<Integer, Integer>> findSimilarWords(int i) {
            var edges = new ArrayList<Pair<Integer, Integer>>();
            for (var k = 0; k < sourceTokens.length; k++) {
                for (var q = 0; q < tokensList[i].length; q++) {
                    var d = similarities[i][q].toSource[k];
                    if (d >= acceptableSimilarity) {
                        edges.add(Pair.of(k, q));
                    }
                }
            }
            return edges;
        }
    }
}
