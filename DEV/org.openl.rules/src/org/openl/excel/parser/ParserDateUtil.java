package org.openl.excel.parser;

import java.util.HashMap;
import java.util.Map;

import org.apache.poi.ss.usermodel.DateUtil;

public final class ParserDateUtil {

    private record CacheKey(int formatIndex, String formatString) {
    }

    private final Map<CacheKey, Boolean> cache = new HashMap<>();

    public boolean isADateFormat(int formatIndex, String formatString) {
        var key = new CacheKey(formatIndex, formatString);
        return cache.computeIfAbsent(key, e -> DateUtil.isADateFormat(formatIndex, formatString));
    }

    public void reset() {
        cache.clear();
    }
}
