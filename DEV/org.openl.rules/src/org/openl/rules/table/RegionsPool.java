package org.openl.rules.table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Regions pool that gives region containing some cell quickly.
 *
 * @author PUdalau
 */
public class RegionsPool {
    @RequiredArgsConstructor
    private static class DisjointInterval {
        /**
         * Orders the intervals by their positions. Two intervals that intersect are equal.
         */
        static final Comparator<DisjointInterval> BY_POSITION = (a, b) -> {
            if (a.right < b.left) {
                return -1;
            }
            if (a.left > b.right) {
                return 1;
            }
            return 0;
        };

        private final int left;
        private final int right;
    }

    /**
     * For each row, the disjoint intervals of the regions that cover it, or {@code null} for a row no region covers.
     * The rows of a sheet are few and dense, so they are found by their number rather than by a hash.
     */
    private final List<@Nullable Map<DisjointInterval, IGridRegion>> rows = new ArrayList<>();

    /**
     * @param region Region to register in the pool
     */
    public void add(IGridRegion region) {
        for (var row = region.getTop(); row <= region.getBottom(); row++) {
            while (rows.size() <= row) {
                rows.add(null);
            }
            var regionsMap = rows.get(row);
            if (regionsMap == null) {
                regionsMap = new TreeMap<>(DisjointInterval.BY_POSITION);
                rows.set(row, regionsMap);
            }
            regionsMap.put(new DisjointInterval(region.getLeft(), region.getRight()), region);
        }
    }

    private void remove(@Nullable IGridRegion region) {
        if (region != null) {
            for (var row = region.getTop(); row <= region.getBottom(); row++) {
                var regionsMap = regionsOf(row);
                if (regionsMap != null) {
                    regionsMap.remove(new DisjointInterval(region.getLeft(), region.getRight()));
                    if (regionsMap.isEmpty()) {
                        rows.set(row, null);
                    }
                }
            }
        }
    }

    /**
     * removes registered region containing specified coordinates.
     */
    public void remove(int column, int row) {
        var region = getRegionContaining(column, row);
        remove(region);
    }

    /**
     * @return returns registered region containing specified coordinates.
     */
    public @Nullable IGridRegion getRegionContaining(int column, int row) {
        var regionsMap = regionsOf(row);
        return regionsMap == null ? null : regionsMap.get(new DisjointInterval(column, column));
    }

    private @Nullable Map<DisjointInterval, IGridRegion> regionsOf(int row) {
        return row >= 0 && row < rows.size() ? rows.get(row) : null;
    }
}
