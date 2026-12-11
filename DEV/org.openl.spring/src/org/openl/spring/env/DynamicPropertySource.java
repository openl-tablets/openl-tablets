package org.openl.spring.env;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;
import org.springframework.core.env.EnumerablePropertySource;

import org.openl.info.OpenLVersion;
import org.openl.util.FileUtils;
import org.openl.util.PropertiesUtils;
import org.openl.util.StringUtils;

/**
 * Loads always actual properties from an external file located in ${openl.home} directory.
 *
 * @author Yury Molchan
 */
// Spring identifies a property source by its name: MutablePropertySources looks sources up and replaces them by name.
@SuppressWarnings("java:S2160")
public class DynamicPropertySource extends EnumerablePropertySource<Object> {
    public static final String PROPS_NAME = "Dynamic properties";

    public static final String OPENL_HOME = "openl.home";
    public static final String OPENL_HOME_SHARED = "openl.home.shared";

    private static final String PROP_VERSION = ".version";
    private static final Set<String> UNDECRYPTABLE = ConcurrentHashMap.newKeySet();

    private final FirewallPropertyResolver resolver;
    private final String appName;

    private final AtomicReference<Map<String, String>> settings = new AtomicReference<>();
    private volatile String version;
    private volatile long timestamp;
    /** The thread saving settings, which reads none from this source while it compares them with the defaults. */
    // Only the identity of the thread is read, so the volatile reference alone publishes it safely.
    @SuppressWarnings("java:S3077")
    private volatile @Nullable Thread comparingWithDefaults;

    public DynamicPropertySource(String appName, FirewallPropertyResolver resolver) {
        super(PROPS_NAME);
        this.resolver = resolver;
        this.appName = appName;
        loadProperties();
    }

    @Override
    public String[] getPropertyNames() {
        return read().keySet().toArray(StringUtils.EMPTY_STRING_ARRAY);
    }

    @Override
    public boolean containsProperty(String name) {
        return read().containsKey(name);
    }

    /** Tells whether the settings file has changed since it was last read, without reading it. */
    public boolean isModified() {
        return getFile().lastModified() != timestamp;
    }

    public boolean reloadIfModified() {
        var modified = isModified();
        if (modified) {
            loadProperties();
        }
        return modified;
    }

    private synchronized void loadProperties() {
        var file = getFile();
        var properties = new LinkedHashMap<String, String>();
        var lastModified = file.lastModified();
        if (file.exists()) {
            try {
                PropertiesUtils.load(file.toPath(), properties::put);
                ConfigLog.LOG.info("+       Load: '{}' ({} properties)", getFile(), properties.size());
            } catch (IOException e) {
                ConfigLog.LOG.error("!     Error:", e);
            }
            version = properties.get(PROP_VERSION);
        } else {
            // If the file does not exist, then it is default settings for the current version.
            version = OpenLVersion.getVersion();
        }
        settings.set(properties);
        timestamp = lastModified;
    }

    /** The settings as other sources see them: none for the thread comparing the saved settings with the defaults. */
    private Map<String, String> read() {
        return Thread.currentThread() == comparingWithDefaults ? Map.of() : settings.get();
    }

    private File getFile() {
        var property = resolver.getProperty(OPENL_HOME_SHARED);
        return new File(property, appName + ".properties");
    }

    @Override
    public String getProperty(String name) {
        if (OPENL_HOME.equals(name) || OPENL_HOME_SHARED.equals(name)) {
            // prevent cycled call
            return null;
        }
        var property = read().get(name);
        if (property == null) {
            return null;
        }
        property = StringUtils.trimToEmpty(property);
        return decode(name, property);
    }

    private static DynamicPropertySource THE;

    public static DynamicPropertySource get() {
        return THE;
    }

    /**
     * Makes the given source the one {@link #get()} returns.
     */
    static void register(DynamicPropertySource source) {
        THE = source;
    }

    /**
     * Returns the OpenL version of these properties.
     */
    public String version() {
        return version;
    }

    /**
     * Stores the given settings, keeping only what differs from the application defaults.
     *
     * <p>A property with a {@code null} value is removed, and settings that leave nothing to store delete the
     * file. Passwords and the properties {@code secret} reports as secret are stored encrypted when a secret key is
     * configured, except the secret key itself under either of its names; a value that cannot be encrypted fails the
     * save, and nothing is stored.
     *
     * <p>The stored file stays newer than what this source has read, so the running application meets it as a
     * change on its next {@link #reloadIfModified()} and reloads its configuration. A caller that stores
     * settings the application already holds — during start-up, for instance — calls {@link #reloadIfModified()}
     * itself right after, otherwise its own write is taken for a change someone made.
     *
     * @param config settings to store, a {@code null} value removing the property
     * @param secret tells the properties whose values are secret
     */
    public synchronized void save(Map<String, String> config, Predicate<String> secret) throws IOException {
        final var properties = new TreeMap<>(settings.get());
        for (Map.Entry<String, String> pair : config.entrySet()) {
            var propertyName = pair.getKey();
            var value = pair.getValue();
            if (value == null) {
                properties.remove(propertyName);
            } else {
                if ((propertyName.endsWith("password") || secret.test(propertyName))
                        && !"secret.key".equals(propertyName) && !"repository.encode.decode.key".equals(propertyName)) {
                    try {
                        value = encodePassword(value);
                    } catch (GeneralSecurityException e) {
                        throw new IOException("The setting '" + propertyName + "' cannot be encrypted.", e);
                    }
                }
                properties.put(propertyName, value);
            }
        }
        var origin = settings.get();

        // Clean up the default values, the ones read with no settings from the file. Other threads keep reading
        // the settings of before until the saved ones replace them.
        comparingWithDefaults = Thread.currentThread();
        try {
            properties.entrySet()
                    .removeIf(e -> Objects.equals(resolver.getRawProperty(e.getKey()), e.getValue()));
        } finally {
            comparingWithDefaults = null;
        }

        // Remove version for correct determining of properties to save
        properties.remove(PROP_VERSION);

        version = OpenLVersion.getVersion();

        if (properties.isEmpty()) {
            settings.set(properties);
            // Nothing to save. Delete old settings.
            var settingsFile = getFile();
            FileUtils.deleteQuietly(settingsFile);
            return;
        }

        // Mark version of the settings for migration purposes, before other threads may read them.
        properties.put(PROP_VERSION, OpenLVersion.getVersion());
        settings.set(properties);

        if (!origin.equals(properties)) {
            // Save the difference only
            writeSettings(properties);
        }
    }

    private String encodePassword(String value) throws GeneralSecurityException {
        var secretKey = getSecretKey();
        var cipher = getCipher();
        if (StringUtils.isNotBlank(value) && StringUtils.isNotBlank(secretKey) && StringUtils.isNotBlank(cipher)) {
            return "ENC(" + PassCoder.encode(value, secretKey, cipher) + ")";
        }
        return value;
    }

    private void writeSettings(Map<String, String> properties) throws IOException {
        var settingsFile = getFile();
        var parent = settingsFile.getParentFile();
        if (!parent.mkdirs() && !parent.exists()) {
            throw new FileNotFoundException("The folder cannot be created. " + parent.getAbsolutePath());
        }
        PropertiesUtils.store(settingsFile.toPath(), properties.entrySet());
    }

    static String decode(String name, String value) {
        if (value == null || !value.startsWith("ENC(") || !value.endsWith(")")) {
            return value;
        }
        try {
            var source = DynamicPropertySource.get();
            var secretKey = source.getSecretKey();
            return secretKey == null
                    ? undecryptable(name)
                    : PassCoder.decode(value.substring(4, value.length() - 1), secretKey, source.getCipher());
        } catch (Exception e) {
            return undecryptable(name);
        }
    }

    private static String undecryptable(String name) {
        if (UNDECRYPTABLE.add(name)) {
            ConfigLog.LOG.warn("!     Cannot decrypt '{}' with the current secret.key, so it is read as empty.", name);
        }
        return "";
    }

    public Map<String, String> getProperties() {
        return settings.get();
    }

    private String getSecretKey() {
        return StringUtils.trimToNull(resolver.getProperty("secret.key"));
    }

    private String getCipher() {
        return StringUtils.trimToNull(resolver.getProperty("secret.cipher"));
    }

}
