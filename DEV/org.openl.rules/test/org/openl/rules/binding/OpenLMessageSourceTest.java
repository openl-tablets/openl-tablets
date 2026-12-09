package org.openl.rules.binding;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OpenLMessageSourceTest {

    @TempDir
    Path folder;

    @Test
    void readsTheFilesAsTheyAreNowOnceTheMessagesAreDropped() throws IOException {
        Files.createDirectories(folder.resolve("i18n"));
        var file = folder.resolve("i18n/message.properties");
        Files.writeString(file, "greeting = Hello\n");
        try (var loader = new URLClassLoader(new URL[] {folder.toUri().toURL()}, null)) {
            var source = new OpenLMessageSource(loader);
            assertEquals("Hello", source.getMessageBundle(Locale.ROOT).msg("greeting"));

            Files.writeString(file, "greeting = Hi\n");
            // The messages read are kept for as long as the source lives.
            assertEquals("Hello", source.getMessageBundle(Locale.ROOT).msg("greeting"));

            source.reload();

            assertEquals("Hi", source.getMessageBundle(Locale.ROOT).msg("greeting"));
        }
    }

    @Test
    void formatsTheSameTextFromManyThreadsAtOnce() throws InterruptedException, ExecutionException {
        var bundle = new OpenLMessageSource.MessageBundle(Map.of("total", "{0,number,#,##0.00} on {1,date,full}"),
            Locale.US);
        var tasks = new ArrayList<Callable<Integer>>();
        for (var t = 0; t < 16; t++) {
            var base = t * 1_000;
            tasks.add(() -> {
                var wrong = 0;
                for (var i = 0; i < 2_000; i++) {
                    var number = base + i + 0.25;
                    var date = new Date((base + i) * 86_400_000L);
                    var expected = String.format(Locale.US, "%,.2f", number) + " on " + String.format(Locale.US,
                        "%tA, %<tB %<te, %<tY",
                        date);
                    if (!expected.equals(bundle.msg("total", number, date))) {
                        wrong++;
                    }
                }
                return wrong;
            });
        }
        try (var executor = Executors.newFixedThreadPool(16)) {
            for (var result : executor.invokeAll(tasks)) {
                assertEquals(0, result.get());
            }
        }
    }
}
