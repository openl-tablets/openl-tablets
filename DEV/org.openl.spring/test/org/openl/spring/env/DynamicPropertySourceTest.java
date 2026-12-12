package org.openl.spring.env;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;

import org.openl.info.OpenLVersion;

class DynamicPropertySourceTest {

    private static final String CLIENT_SECRET = "security.oauth2.client-secret";
    private static final String CIPHER = "AES/CBC/PKCS5Padding";

    @TempDir
    private Path home;

    @AfterEach
    void forgetTheSource() {
        DynamicPropertySource.register(null);
    }

    @Test
    void storesThePasswordsAndTheSecretsEncrypted() throws IOException {
        var settings = settings(Map.of("secret.key", "MyMasterPassword", "secret.cipher", CIPHER));
        DynamicPropertySource.register(settings);

        settings.save(Map.of(CLIENT_SECRET, "oauth2-client-secret-value",
                "repository.design.password", "MyDbPassword",
                "user.mode", "multi"), CLIENT_SECRET::equals);

        var stored = stored();
        assertTrue(stored.contains(CLIENT_SECRET + "=ENC("), stored);
        assertTrue(stored.contains("repository.design.password=ENC("), stored);
        assertTrue(stored.contains("user.mode=multi"), stored);
        assertEquals("oauth2-client-secret-value", settings.getProperty(CLIENT_SECRET));
    }

    @Test
    void storesTheSecretsAsTypedWithoutASecretKey() throws IOException {
        var settings = settings(Map.of());

        settings.save(Map.of(CLIENT_SECRET, "oauth2-client-secret-value"), CLIENT_SECRET::equals);

        assertTrue(stored().contains(CLIENT_SECRET + "=oauth2-client-secret-value"), stored());
        assertEquals("oauth2-client-secret-value", settings.getProperty(CLIENT_SECRET));
    }

    @Test
    void storesTheSecretKeyAsTypedUnderEitherOfItsNames() throws IOException {
        var settings = settings(Map.of("secret.key", "MyMasterPassword", "secret.cipher", CIPHER));

        settings.save(Map.of("secret.key", "NewKey", "repository.encode.decode.key", "FormerKey"), name -> true);

        assertTrue(stored().contains("secret.key=NewKey"), stored());
        assertTrue(stored().contains("repository.encode.decode.key=FormerKey"), stored());
    }

    @Test
    void readsASecretAsEmptyWithAnotherSecretKeyOrWithoutOne() throws IOException {
        settings(Map.of("secret.key", "MyMasterPassword", "secret.cipher", CIPHER))
                .save(Map.of(CLIENT_SECRET, "oauth2-client-secret-value"), CLIENT_SECRET::equals);

        assertEquals("", readWith(Map.of("secret.key", "AnotherKey", "secret.cipher", CIPHER)));
        assertEquals("", readWith(Map.of()));
    }

    @Test
    void storesNothingWhenASecretCannotBeEncrypted() {
        var settings = settings(Map.of("secret.key", "MyMasterPassword", "secret.cipher", "Unknown"));

        assertThrows(IOException.class, () -> settings.save(Map.of(CLIENT_SECRET, "oauth2-client-secret-value",
                "user.mode", "multi"), CLIENT_SECRET::equals));

        assertFalse(Files.exists(home.resolve("webstudio.properties")));
        assertNull(settings.getProperty(CLIENT_SECRET));
    }

    @Test
    void holdsTheVersionAmongTheSavedSettingsAndForgetsThemAllWhenNothingDiffers() throws IOException {
        var settings = settings(Map.of());

        settings.save(Map.of("user.mode", "multi"), name -> false);

        assertEquals(Map.of("user.mode", "multi", ".version", OpenLVersion.getVersion()), settings.getProperties());
        assertTrue(stored().contains(".version="), stored());

        var removed = new HashMap<String, String>();
        removed.put("user.mode", null);
        settings.save(removed, name -> false);

        assertEquals(Map.of(), settings.getProperties());
        assertFalse(Files.exists(home.resolve("webstudio.properties")));
    }

    @Test
    void keepsTheSettingsBeforeABrokenUnicodeEscapeAndLogsTheFailure() throws IOException {
        Files.writeString(home.resolve("webstudio.properties"), "user.mode=multi\npath=C:\\users\n");

        var settings = settings(Map.of());

        assertEquals("multi", settings.getProperty("user.mode"));
        assertNull(settings.getProperty("path"));
    }

    /** Other threads keep reading the settings of before while the saved ones are compared with the defaults. */
    @Test
    void keepsTheSettingsReadableByOtherThreadsWhileSaving() throws IOException {
        Files.writeString(home.resolve("webstudio.properties"), "user.mode=multi\n");
        var sources = new MutablePropertySources();
        sources.addFirst(new MapPropertySource("test", Map.of("openl.home.shared", home.toString())));
        var settings = new DynamicPropertySource("webstudio", new FirewallPropertyResolver(sources));
        var seenBySaving = new HashMap<String, Object>();
        var seenByOthers = new HashMap<String, Object>();
        sources.addLast(settings);
        sources.addLast(new PropertySource<>("defaults") {
            @Override
            public Object getProperty(String name) {
                if ("user.mode".equals(name)) {
                    seenBySaving.put(name, String.valueOf(settings.getProperty(name)));
                    seenByOthers.put(name, CompletableFuture.supplyAsync(() -> settings.getProperty(name)).join());
                }
                return null;
            }
        });

        settings.save(Map.of("user.mode", "single"), name -> false);

        assertEquals(Map.of("user.mode", "null"), seenBySaving);
        assertEquals(Map.of("user.mode", "multi"), seenByOthers);
        assertEquals("single", settings.getProperty("user.mode"));
    }

    @Test
    void keepsTheSettingsWhenTheDefaultsCannotBeRead() throws IOException {
        Files.writeString(home.resolve("webstudio.properties"), "user.mode=multi\n");
        var sources = new MutablePropertySources();
        sources.addFirst(new MapPropertySource("test", Map.of("openl.home.shared", home.toString())));
        var settings = new DynamicPropertySource("webstudio", new FirewallPropertyResolver(sources));
        sources.addLast(new PropertySource<>("broken") {
            @Override
            public Object getProperty(String name) {
                throw new IllegalStateException("broken");
            }
        });

        var changes = Map.of("user.mode", "single");
        assertThrows(IllegalStateException.class, () -> settings.save(changes, name -> false));

        assertEquals("multi", settings.getProperty("user.mode"));
    }

    private DynamicPropertySource settings(Map<String, Object> secret) {
        var properties = new HashMap<>(secret);
        properties.put("openl.home.shared", home.toString());
        var sources = new MutablePropertySources();
        sources.addFirst(new MapPropertySource("test", properties));
        return new DynamicPropertySource("webstudio", new FirewallPropertyResolver(sources));
    }

    private String readWith(Map<String, Object> secret) {
        var settings = settings(secret);
        DynamicPropertySource.register(settings);
        return settings.getProperty(CLIENT_SECRET);
    }

    private String stored() throws IOException {
        return Files.readString(home.resolve("webstudio.properties"));
    }
}
