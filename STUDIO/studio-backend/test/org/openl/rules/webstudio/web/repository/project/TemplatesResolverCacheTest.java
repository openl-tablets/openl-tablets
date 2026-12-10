package org.openl.rules.webstudio.web.repository.project;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

/**
 * Pins that the templates of a category are read once, however many requests ask for them at the same time: the
 * resolver is shared by every request of the application.
 *
 * @author Yury Molchan
 */
class TemplatesResolverCacheTest {

    @Test
    void requestsAskingAtOnceReadTheTemplatesOnce() throws Exception {
        var reads = new AtomicInteger();
        var secondRead = new CountDownLatch(2);
        var resolver = new TemplatesResolver() {
            @Override
            public ProjectFile[] getProjectFiles(String category, String templateName) {
                return new ProjectFile[0];
            }

            @Override
            protected List<String> resolveCategories() {
                return List.of("examples");
            }

            @Override
            protected List<String> resolveTemplates(String category) {
                reads.incrementAndGet();
                secondRead.countDown();
                try {
                    // Gives a second request the time to read the templates as well, if it is let to
                    secondRead.await(500, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return List.of("Example 1");
            }
        };

        try (var requests = Executors.newFixedThreadPool(2)) {
            var first = requests.submit(() -> resolver.getTemplates("examples"));
            var second = requests.submit(() -> resolver.getTemplates("examples"));
            assertEquals(List.of("Example 1"), first.get());
            assertEquals(List.of("Example 1"), second.get());
        }

        assertEquals(1, reads.get(), "the templates of a category must be read once");
    }
}
