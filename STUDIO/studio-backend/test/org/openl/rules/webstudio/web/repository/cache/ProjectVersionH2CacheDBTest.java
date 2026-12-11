package org.openl.rules.webstudio.web.repository.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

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
