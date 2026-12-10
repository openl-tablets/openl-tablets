package org.openl.rules.convertor;

import java.util.Locale;

final class LocaleDependConvertor {

    private LocaleDependConvertor() {
    }

    private static final String LOCALE_COUNTRY = "US";
    private static final String LOCALE_LANG = "en";

    /** The locale of dates in cells: the system properties {@code org.openl.locale.*} at the start, or US English. */
    private static final Locale LOCALE = new Locale.Builder()
            .setLanguage(System.getProperty("org.openl.locale.lang", LOCALE_LANG))
            .setRegion(System.getProperty("org.openl.locale.country", LOCALE_COUNTRY))
            .build();

    static Locale getLocale() {
        return LOCALE;
    }
}
