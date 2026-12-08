package org.openl.util;

import java.util.Locale;

/**
 * Util class to get operating system information.
 */
public final class OS {

    private OS() {
    }

    private static final String OS_NAME = System.getProperty("os.name", "unknown").toLowerCase(Locale.ROOT);

    public static boolean isWindows() {
        return OS_NAME.contains("win");
    }
}
