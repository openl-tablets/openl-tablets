package org.openl.rules.webstudio.web.repository.cache;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Where the version cache keeps its database.
 *
 * @author Yury Molchan
 */
class H2CacheDBTest {

    @TempDir
    private Path first;

    @TempDir
    private Path second;

    @Test
    void keepsEachCacheInTheHomeItWasGiven() throws IOException {
        var firstCache = new ProjectVersionH2CacheDB();
        firstCache.setOpenLHome(first.toString());
        var secondCache = new ProjectVersionH2CacheDB();
        secondCache.setOpenLHome(second.toString());

        firstCache.setCacheCalculatedState(true);
        firstCache.closeDb();

        assertTrue(Files.exists(first.resolve("cache/projectsCache.mv.db")));
        assertFalse(Files.exists(second.resolve("cache/projectsCache.mv.db")));
    }

    @Test
    void closesItsConnectionsWhenItIsClosed() throws IOException {
        var cache = new ProjectVersionH2CacheDB();
        cache.setOpenLHome(first.toString());
        cache.setCacheCalculatedState(true);

        cache.close();

        assertThrows(IOException.class, cache::isCacheCalculated);
    }
}
