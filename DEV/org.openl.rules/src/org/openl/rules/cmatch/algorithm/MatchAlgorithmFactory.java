package org.openl.rules.cmatch.algorithm;

public class MatchAlgorithmFactory {

    private MatchAlgorithmFactory() {
    }

    /**
     * Get compiler for algorithm by its name.
     * <p>
     * You can pass {@literal null} as {@literal nameOfAlgorithm} to get compiler for default algorithm.
     *
     * @param nameOfAlgorithm name of algorithm
     * @return compiler for algorithm
     * @throws IllegalArgumentException if no algorithm is registered for that name
     */
    public static IMatchAlgorithmCompiler getAlgorithm(String nameOfAlgorithm) {
        return switch (nameOfAlgorithm) {
            case "MATCH" -> new MatchAlgorithmCompiler();
            case "WEIGHTED" -> new WeightAlgorithmCompiler();
            case "SCORE" -> new ScoreAlgorithmCompiler();
            case null -> new MatchAlgorithmCompiler();
            default -> throw new IllegalArgumentException(
                    "Cannot find algorithm for name '%s'.".formatted(nameOfAlgorithm));
        };
    }
}
