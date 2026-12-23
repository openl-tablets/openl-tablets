package org.openl.rules.webstudio.web.repository.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.common.impl.RepositoryProjectVersionImpl;
import org.openl.rules.common.impl.RepositoryVersionInfoImpl;
import org.openl.rules.webstudio.web.repository.cache.ProjectVersionH2CacheDB.RepoType;

/**
 * The hashes of the project versions the version cache keeps, and how it finds them.
 *
 * @author Yury Molchan
 */
class ProjectVersionH2CacheDBTest {

    @TempDir
    private Path home;

    @Test
    void findsTheHashOfAVersionAndTheVersionOfAHashThroughIndexes() throws IOException, SQLException {
        var cache = new ProjectVersionH2CacheDB();
        cache.setOpenLHome(home.toString());
        var createdAt = new Date(1_000_000);
        var version = new RepositoryProjectVersionImpl("a1", new RepositoryVersionInfoImpl(createdAt, "jdoe"), false);

        cache.insertProject("Rules", version, "hash-1", RepoType.DESIGN);
        // A version of the cache other than the current one is created anew, its indexes too
        cache.setCacheCalculatedState(true);
        cache.insertProject("Rules", version, "hash-1", RepoType.DESIGN);

        assertEquals("hash-1", cache.getHash("Rules", version.getVersionName(), createdAt, RepoType.DESIGN));
        assertNull(cache.getHash("Rules", version.getVersionName(), createdAt, RepoType.DEPLOY));
        assertEquals(version.getVersionName(), cache.getVersion("Rules", "hash-1", RepoType.DESIGN).version());
        cache.closeDb();
        cache.close();

        assertEquals(List.of("VERSION_HASHES_BY_HASH", "VERSION_HASHES_BY_VERSION"), indexes());
    }

    @Test
    void keepsTheLastIndexedStateOfAProjectInEachBranch() throws IOException {
        var cache = cacheOf();
        var first = new IndexedState("Rules", "a1", 1_000L);
        var second = new IndexedState("Rules", "a2", null);
        var unknown = new IndexedState("Rules", null, null);

        cache.saveIndexedState("design", "DESIGN/Rules", "main", first);
        cache.saveIndexedState("design", "DESIGN/Rules", "main", second);
        cache.saveIndexedState("design", "DESIGN/Rules", "", unknown);
        cache.saveIndexedState("other", "DESIGN/Rules", "main", first);

        assertEquals(Map.of("main", second, "", unknown), cache.getIndexedStates("design", "DESIGN/Rules"));
        assertEquals(Map.of(), cache.getIndexedStates("design", "DESIGN/Other"));

        // The first question about the state of the cache finds no version of it and creates it anew
        cache.setCacheCalculatedState(true);
        assertEquals(Map.of(), cache.getIndexedStates("design", "DESIGN/Rules"));
        cache.closeDb();
        cache.close();
    }

    /** The settings decide which revisions the cache holds and what their hashes count. */
    @Test
    void dropsWhatOtherSettingsBuilt() throws IOException {
        var version = new RepositoryProjectVersionImpl("a1",
                new RepositoryVersionInfoImpl(new Date(1_000_000), "jdoe"), false);
        try (var cache = cacheOf("**/.idea/**", "pom.xml")) {
            cache.setCacheCalculatedState(true);
            cache.insertProject("Rules", version, "hash-1", RepoType.DESIGN);
            cache.saveIndexedState("design", "DESIGN/Rules", "main", new IndexedState("Rules", "a1", null));
            cache.closeDb();
        }

        try (var cache = cacheOf("**/.idea/**", "pom.xml")) {
            assertTrue(cache.isCacheCalculated());
            assertFalse(cache.isCacheEmpty());
            cache.closeDb();
        }

        try (var cache = cacheOf("**/.idea/**", "")) {
            assertFalse(cache.isCacheCalculated());
            assertTrue(cache.isCacheEmpty());
            assertEquals(Map.of(), cache.getIndexedStates("design", "DESIGN/Rules"));
            cache.closeDb();
        }
    }

    private ProjectVersionH2CacheDB cacheOf(String... settings) {
        var cache = new ProjectVersionH2CacheDB();
        cache.setOpenLHome(home.toString());
        cache.setSettings(settings);
        return cache;
    }

    @Test
    void keepsAVersionWhoseAuthorHasANameLongerThanItsColumn() throws IOException {
        var cache = new ProjectVersionH2CacheDB();
        cache.setOpenLHome(home.toString());
        var author = "Maximilian-Alexander Montgomery-Fitzwilliam von Habsburg";
        var version = new RepositoryProjectVersionImpl("a1",
                new RepositoryVersionInfoImpl(new Date(1_000_000), author), false);

        cache.insertProject("Rules", version, "hash-1", RepoType.DESIGN);

        var found = cache.getVersion("Rules", "hash-1", RepoType.DESIGN);
        cache.closeDb();
        cache.close();
        assertEquals("a1", found.version());
        assertEquals(author.substring(0, 50), found.createdBy());
    }

    /** The indexes of the table of the hashes, as the database file holds them. */
    private List<String> indexes() throws SQLException {
        var url = "jdbc:h2:" + home + "/cache/projectsCache";
        try (var connection = DriverManager.getConnection(url);
             var result = connection.createStatement().executeQuery("""
                     SELECT INDEX_NAME FROM INFORMATION_SCHEMA.INDEXES
                     WHERE TABLE_NAME = 'VERSION_HASHES' ORDER BY INDEX_NAME""")) {
            var names = new ArrayList<String>();
            while (result.next()) {
                names.add(result.getString(1));
            }
            return names;
        }
    }
}
