package org.openl.rules.table;

import java.util.ArrayList;
import java.util.Collections;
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
     * For each row from {@link #firstRow}, the disjoint intervals of the regions that cover it, or {@code null} for a
     * row no region covers. The rows of a sheet are few and dense, so they are found by their number rather than by a
     * hash, and the empty rows above the regions take no more room than the rows they cover.
     */
    final List<@Nullable Map<DisjointInterval, IGridRegion>> rows = new ArrayList<>();
    private int firstRow;

    /**
     * @param region Region to register in the pool
     */
    public void add(IGridRegion region) {
        var top = region.getTop();
        if (rows.isEmpty()) {
            firstRow = top;
        } else if (top < firstRow) {
            // Grows by at least the rows kept, so that the regions of a sheet added from the bottom up take
            // linear time
            var newFirstRow = Math.clamp((long) firstRow - rows.size(), Math.min(0, top), top);
            rows.addAll(0, Collections.nCopies(firstRow - newFirstRow, null));
            firstRow = newFirstRow;
        }
        for (var row = top; row <= region.getBottom(); row++) {
            var index = row - firstRow;
            while (rows.size() <= index) {
                rows.add(null);
            }
            var regionsMap = rows.get(index);
            if (regionsMap == null) {
                regionsMap = new TreeMap<>(DisjointInterval.BY_POSITION);
                rows.set(index, regionsMap);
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
                        rows.set(row - firstRow, null);
                    }
                }
            }
            trim();
        }
    }

    /**
     * Drops the rows below the last region. The rows above the first one stay until no region is left, so that
     * removing regions from the top down does not move the others each time.
     */
    private void trim() {
        while (!rows.isEmpty() && rows.getLast() == null) {
            rows.removeLast();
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
        var index = row - firstRow;
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }
}
