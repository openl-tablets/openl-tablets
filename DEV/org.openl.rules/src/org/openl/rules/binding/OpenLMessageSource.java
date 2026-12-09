package org.openl.rules.binding;

import java.io.IOException;
import java.net.URL;
import java.text.MessageFormat;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.util.CollectionUtils;
import org.openl.util.PropertiesUtils;
import org.openl.util.StringUtils;

/**
 * OpenL Project MessageSource service. Loads all i18n message properties for required {@link Locale}
 */
@RequiredArgsConstructor
@Slf4j
public class OpenLMessageSource {


    /** The folder of a project its localization files are in, which the rules read the messages from. */
    public static final String FOLDER = "i18n";

    private static final String DEFAULT_MSG_SRC = FOLDER + "/message";

    private final ClassLoader classLoader;

    // Cache to hold already loaded properties per locale.
    private final Map<Locale, MessageBundle> cacheLocalProperties = new ConcurrentHashMap<>();
    // Cache to hold already loaded properties per name.
    private final Map<String, Map<String, String>> cacheProperties = new ConcurrentHashMap<>();

    /**
     * Get message bundle for target {@link Locale}
     *
     * @param locale target locale
     * @return merged message bundle for target {@link Locale} or empty
     */
    public MessageBundle getMessageBundle(Locale locale) {
        // seems like no cache for target locale yet
        return cacheLocalProperties.computeIfAbsent(locale, this::loadMessageBundle);
    }

    /**
     * Drops the messages read so far, so that the next call reads the localization files as they are now.
     *
     * <p>A compiled project keeps its messages for as long as it lives. OpenL Studio drops them when the files are
     * written, rather than compiling the project again.
     */
    public void reload() {
        cacheLocalProperties.clear();
        cacheProperties.clear();
    }

    private MessageBundle loadMessageBundle(Locale locale) {
        return loadMessageBundle(DEFAULT_MSG_SRC, locale);
    }

    private Map<String, String> getProperties(String basename) {
        return cacheProperties.computeIfAbsent(basename, this::loadProperties);
    }

    private Map<String, String> loadProperties(String basename) {
        var result = new HashMap<String, String>();

        var propFileName = basename + ".properties";
        var url = classLoader.getResource(propFileName);
        if (url != null) {
            try {
                read(url, result::put);
            } catch (IOException ex) {
                log.error("Failed to process resource '{}'", url, ex);
            }
            Enumeration<URL> urls = null;
            try {
                urls = classLoader.getResources(propFileName);
            } catch (IOException ex) {
                log.error("Failed to collect resources for '{}'", propFileName, ex);
            }
            if (urls != null) {
                while (urls.hasMoreElements()) {
                    var url1 = urls.nextElement();
                    try {
                        read(url1, result::putIfAbsent);
                    } catch (IOException ex) {
                        log.error("Failed to process resource '{}'", url1, ex);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Reads the messages of a localization file in UTF-8. A <code>&#92;u</code> not followed by four hexadecimal
     * digits breaks only its own text, which is read as written: the other messages are read as usual.
     */
    private static void read(URL url, BiConsumer<String, @Nullable String> into) throws IOException {
        try (var input = url.openStream()) {
            PropertiesUtils.readEntries(input, false).forEach(entry -> into.accept(entry.key(), entry.value()));
        }
    }

    /**
     * Loads the bundle for the given properties basename and Locale, appending language code, country code, and variant
     * code.
     * <p>
     * For example, basename "messages", Locale "de_AT_oo" &rarr; "messages_de_AT_OO", "messages_de_AT", "messages_de".
     * <p>
     * Follows the rules defined by {@link java.util.Locale#toString()}.
     *
     * @param basename the basename of the bundle
     * @return the message bundle
     */
    private MessageBundle loadMessageBundle(String basename, Locale locale) {
        var language = locale.getLanguage();
        var country = locale.getCountry();
        var variant = locale.getVariant();
        var temp = new StringBuilder(basename);

        var properties = new HashMap<>(getProperties(basename));

        temp.append('_');
        if (StringUtils.isNotEmpty(language)) {
            temp.append(language);
            properties.putAll(getProperties(temp.toString()));
        }

        temp.append('_');
        if (StringUtils.isNotEmpty(country)) {
            temp.append(country);
            properties.putAll(getProperties(temp.toString()));
        }

        if (StringUtils.isNotEmpty(variant) && (StringUtils.isNotEmpty(language) || StringUtils.isNotEmpty(country))) {
            temp.append('_').append(variant);
            properties.putAll(getProperties(temp.toString()));
        }

        return new MessageBundle(properties, locale);
    }

    @RequiredArgsConstructor
    public static class MessageBundle {

        private final Map<String, String> properties;
        private final Locale locale;

        // Parsed message texts. A format is not thread-safe, so each call formats with its own copy.
        private final Map<String, MessageFormat> cachedMessageFormats = new ConcurrentHashMap<>();

        /** Whether the bundle has a text for the code. */
        public boolean has(String code) {
            return properties.get(code) != null;
        }

        public @Nullable String msg(@Nullable String code, Object... args) {
            if (code == null) {
                return null;
            }
            var msg = properties.get(code);
            if (msg == null) {
                return code;
            }
            if (CollectionUtils.isEmpty(args)) {
                return msg;
            }
            var format = cachedMessageFormats.computeIfAbsent(msg, x -> new MessageFormat(x, locale));
            return ((MessageFormat) format.clone()).format(args);
        }
    }

}
