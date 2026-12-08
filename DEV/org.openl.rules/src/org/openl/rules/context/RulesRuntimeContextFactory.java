package org.openl.rules.context;

import java.util.Locale;

public final class RulesRuntimeContextFactory {

    private RulesRuntimeContextFactory() {
        // Utility class
    }

    private static final ThreadLocal<Locale> LOCALE_HOLDER = new ThreadLocal<>();

    public static void setLocale(Locale locale) {
        LOCALE_HOLDER.set(locale);
    }

    /** The locale of the request the thread serves, or {@link Locale#ROOT} when no request gave one. */
    public static Locale getLocale() {
        var locale = LOCALE_HOLDER.get();
        return locale == null ? Locale.ROOT : locale;
    }

    public static void removeLocale() {
        LOCALE_HOLDER.remove();
    }

    public static IRulesRuntimeContext buildRulesRuntimeContext() {
        var rulesRuntimeContext = new DefaultRulesRuntimeContext();
        rulesRuntimeContext.setLocale(LOCALE_HOLDER.get());
        return rulesRuntimeContext;
    }
}
