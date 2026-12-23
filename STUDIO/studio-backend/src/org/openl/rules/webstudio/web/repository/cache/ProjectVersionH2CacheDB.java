package org.openl.rules.webstudio.web.repository.cache;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import org.openl.rules.common.ProjectVersion;
import org.openl.util.db.SqlDBUtils;

public class ProjectVersionH2CacheDB extends H2CacheDB {

    private static final String EQUALS_PARAM_AND = "=? AND ";

    enum RepoType {
        DESIGN,
        DEPLOY
    }

    private static final String CACHE_NAME = "projectsCache";

    // cache table fields
    private static final String TABLE_NAME = "VERSION_HASHES";
    // 3: the content hash became SHA-256; a cache of another version is dropped and indexed again
    // 4: the content hash leaves out the protected files, as a deployment does
    // 5: a commit of another project is no version of a project
    // 6: the cache keeps the settings it is built by
    private static final int CACHE_VERSION = 6;
    private static final String PROJECT_NAME = "project_name";
    private static final String VERSION = "version";
    private static final String HASH = "hash";
    private static final String CREATED_AT = "created_at";
    private static final String CREATED_BY = "created_by";
    private static final String REPOSITORY = "repository";
    private static final int CREATED_BY_LENGTH = 50;

    private static final String CREATE_QUERY = "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + "(" + PROJECT_NAME + " varchar(1000)," + VERSION + " varchar(50), " + CREATED_AT + " TIMESTAMP, " + CREATED_BY + " varchar(" + CREATED_BY_LENGTH + "), " + HASH + " varchar(64), " + REPOSITORY + " varchar(6))";
    private static final String SELECT_VERSION_QUERY = "SELECT " + VERSION + ", " + CREATED_AT + ", " + CREATED_BY + " FROM " + TABLE_NAME + " WHERE " + PROJECT_NAME + EQUALS_PARAM_AND + HASH + EQUALS_PARAM_AND + REPOSITORY + "=? ORDER BY " + CREATED_AT + " DESC FETCH FIRST 1 ROW ONLY";
    private static final String SELECT_HASH_QUERY = "SELECT " + HASH + " FROM " + TABLE_NAME + " WHERE " + CREATED_AT + EQUALS_PARAM_AND + PROJECT_NAME + EQUALS_PARAM_AND + REPOSITORY + EQUALS_PARAM_AND + VERSION + "=?";
    private static final String INSERT_QUERY = "INSERT INTO " + TABLE_NAME + "(" + PROJECT_NAME + ", " + VERSION + ", " + CREATED_AT + ", " + CREATED_BY + ", " + HASH + ", " + REPOSITORY + ") values" + "(?,?,?,?,?,?)";
    /** Finds the hash of a version, which every version indexed asks for before it is hashed. */
    private static final String CREATE_VERSION_INDEX_QUERY = "CREATE INDEX IF NOT EXISTS VERSION_HASHES_BY_VERSION ON "
            + TABLE_NAME + "(" + PROJECT_NAME + ", " + VERSION + ")";
    /** Finds the design version of a deployed project by its hash. */
    private static final String CREATE_HASH_INDEX_QUERY = "CREATE INDEX IF NOT EXISTS VERSION_HASHES_BY_HASH ON "
            + TABLE_NAME + "(" + PROJECT_NAME + ", " + HASH + ")";
    private static final String SELECT_COUNT_QUERY = "SELECT COUNT(*) FROM " + TABLE_NAME;
    private static final String DROP_QUERY = "DROP TABLE IF EXISTS " + TABLE_NAME;

    /** The state of each project in each branch that the cache holds all the revisions up to. */
    private static final String BRANCH = "branch";
    private static final String REVISION = "revision";
    private static final String CHANGED_AT = "changed_at";
    private static final String CREATE_INDEXED_QUERY = """
            CREATE TABLE IF NOT EXISTS INDEXED_STATES(repository_id varchar(1000), project_path varchar(1000),
            branch varchar(1000), project_name varchar(1000), revision varchar(1100), changed_at BIGINT,
            PRIMARY KEY(repository_id, project_path, branch))""";
    private static final String SELECT_INDEXED_QUERY =
            "SELECT * FROM INDEXED_STATES WHERE repository_id=? AND project_path=?";
    private static final String MERGE_INDEXED_QUERY = """
            MERGE INTO INDEXED_STATES(repository_id, project_path, branch, project_name, revision, changed_at)
            KEY(repository_id, project_path, branch) VALUES(?,?,?,?,?,?)""";
    private static final String DROP_INDEXED_QUERY = "DROP TABLE IF EXISTS INDEXED_STATES";

    private static final String STATE_TABLE_NAME = "CACHE_STATE";
    private static final String STATE = "state";
    private static final String SETTINGS = "settings";

    private static final String CREATE_CACHE_STATE_QUERY = "CREATE TABLE IF NOT EXISTS " + STATE_TABLE_NAME + "(" + STATE + " BOOL," + VERSION + " INT," + SETTINGS + " varchar)";
    private static final String INSERT_CACHE_STATE_QUERY = "INSERT INTO  " + STATE_TABLE_NAME + "(" + STATE + "," + VERSION + "," + SETTINGS + ") VALUES (FALSE, " + CACHE_VERSION + ", ?)";
    private static final String UPDATE_CACHE_STATE_QUERY = "UPDATE " + STATE_TABLE_NAME + " SET " + STATE + " = ?";
    private static final String SELECT_CACHE_STATE_QUERY = "SELECT * FROM " + STATE_TABLE_NAME;
    private static final String DROP_STATE_QUERY = "DROP TABLE IF EXISTS " + STATE_TABLE_NAME;
    private static final String CHECK_STATE_QUERY = "SELECT * FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME ='" + STATE_TABLE_NAME + "'";

    /** Whether the tables and the indexes of the hashes were created since the cache was last created anew. */
    private volatile boolean tablesReady;

    /** The settings the cache is built by. */
    private String builtBy = "";

    public ProjectVersionH2CacheDB() {
        super(CACHE_NAME);
    }

    /**
     * Sets the settings that decide which revisions the cache holds and which files their hashes count. The cache
     * drops all it holds when other settings built it.
     */
    public void setSettings(String... settings) {
        builtBy = String.join("\n", settings);
    }

    void insertProject(String projectName,
                       ProjectVersion version,
                       String hash,
                       RepoType repoType) throws IOException {
        execute(this::ensureCacheExist, INSERT_QUERY, statement -> {
            statement.setString(1, projectName);
            statement.setString(2, version.getVersionName());
            statement.setTimestamp(3, new Timestamp(version.getVersionInfo().getCreatedAt().getTime()));
            // An author named longer than the column is kept by the start of the name, so the version is cached
            statement.setString(4, StringUtils.left(version.getVersionInfo().getCreatedBy(), CREATED_BY_LENGTH));
            statement.setString(5, hash);
            statement.setString(6, repoType.name());
        }, null);
    }

    public boolean isCacheEmpty() throws IOException {
        return execute(this::ensureCacheExist, SELECT_COUNT_QUERY, statement -> {
        }, rs -> {
            var count = 0;
            while (rs.next()) {
                count = rs.getInt(1);
            }
            return count == 0;
        });
    }

    public String getHash(String name, String version, Date createdAt, RepoType repoType) throws IOException {
        return execute(this::ensureCacheExist, SELECT_HASH_QUERY, statement -> {
            statement.setTimestamp(1, new Timestamp(createdAt.getTime()));
            statement.setString(2, name);
            statement.setString(3, repoType.name());
            statement.setString(4, version);
        }, rs -> {
            String hash = null;
            while (rs.next()) {
                hash = rs.getString(HASH);
            }
            return hash;
        });
    }

    /**
     * Returns the latest version of a project whose content has the given hash.
     *
     * @return the version, or {@code null} when no version of that project has that content
     */
    public CachedProjectVersion getVersion(String name, String hash, RepoType repoType) throws IOException {
        return execute(this::ensureCacheExist, SELECT_VERSION_QUERY, statement -> {
            statement.setString(1, name);
            statement.setString(2, hash);
            statement.setString(3, repoType.name());
        }, rs -> rs.next()
                ? new CachedProjectVersion(rs.getString(VERSION), rs.getTimestamp(CREATED_AT), rs.getString(CREATED_BY))
                : null);
    }

    /**
     * The states of a design project whose revisions are cached, by the branch that was in each of them. The branch of
     * a repository without branches is an empty text.
     */
    Map<String, IndexedState> getIndexedStates(String repositoryId, String projectPath) throws IOException {
        return execute(this::ensureCacheExist, SELECT_INDEXED_QUERY, statement -> {
            statement.setString(1, repositoryId);
            statement.setString(2, projectPath);
        }, rs -> {
            var states = new HashMap<String, IndexedState>();
            while (rs.next()) {
                states.put(rs.getString(BRANCH),
                        new IndexedState(rs.getString(PROJECT_NAME),
                                rs.getString(REVISION),
                                rs.getObject(CHANGED_AT, Long.class)));
            }
            return states;
        });
    }

    /** Remembers that the revisions of the project in the branch are cached up to the state. */
    void saveIndexedState(String repositoryId,
                          String projectPath,
                          String branch,
                          IndexedState state) throws IOException {
        execute(this::ensureCacheExist, MERGE_INDEXED_QUERY, statement -> {
            statement.setString(1, repositoryId);
            statement.setString(2, projectPath);
            statement.setString(3, branch);
            statement.setString(4, state.name());
            statement.setString(5, state.revision());
            statement.setObject(6, state.changedAt());
        }, null);
    }

    /**
     * Runs a statement in a transaction of a connection of its own, after the tables it needs are ensured.
     *
     * @param reader reads the result of a query, or {@code null} for an update
     * @return what the reader returned, or {@code null} for an update
     */
    private <T> T execute(Step<Connection, IOException> ensure,
                          String sql,
                          Step<PreparedStatement, SQLException> binder,
                          @Nullable Reader<T> reader) throws IOException {
        Connection connection = null;
        PreparedStatement statement = null;
        ResultSet rs = null;
        try {
            connection = getDBConnection();
            connection.setAutoCommit(false);
            ensure.accept(connection);
            statement = connection.prepareStatement(sql);
            binder.accept(statement);
            T result = null;
            if (reader == null) {
                statement.executeUpdate();
            } else {
                rs = statement.executeQuery();
                result = reader.read(rs);
            }
            connection.commit();
            return result;
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            SqlDBUtils.safeClose(rs);
            SqlDBUtils.safeClose(statement);
            SqlDBUtils.safeClose(connection);
        }
    }

    private interface Step<T, E extends Exception> {
        void accept(T target) throws E;
    }

    private interface Reader<T> {
        T read(ResultSet rs) throws SQLException;
    }

    /**
     * Creates the tables of the hashes and the states, with the indexes the lookups of a hash need, once: every version
     * indexed looks its hash up, so a lookup that reads the whole table makes indexing a repository quadratic in its
     * versions.
     */
    private void ensureCacheExist(Connection connection) throws IOException {
        if (tablesReady) {
            return;
        }
        try (var statement = connection.createStatement()) {
            statement.executeUpdate(CREATE_QUERY);
            statement.executeUpdate(CREATE_VERSION_INDEX_QUERY);
            statement.executeUpdate(CREATE_HASH_INDEX_QUERY);
            statement.executeUpdate(CREATE_INDEXED_QUERY);
            connection.commit();
        } catch (SQLException e) {
            throw new IOException(e);
        }
        tablesReady = true;
    }

    public void setCacheCalculatedState(boolean state) throws IOException {
        execute(this::ensureCacheStateExist,
                UPDATE_CACHE_STATE_QUERY,
                statement -> statement.setBoolean(1, state),
                null);
    }

    public boolean isCacheCalculated() throws IOException {
        return execute(this::ensureCacheStateExist, SELECT_CACHE_STATE_QUERY, statement -> {
        }, rs -> {
            var state = false;
            while (rs.next()) {
                state = rs.getBoolean(STATE);
            }
            return state;
        });
    }

    void closeDb() throws IOException {
        try (var connection = getDBConnection(); var statement = connection.createStatement()) {
            statement.execute("SHUTDOWN");
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    private void recreateCache(Connection connection) throws IOException {
        try (var statement = connection.createStatement()) {
            statement.executeUpdate(DROP_QUERY);
            // The states tell what the dropped table held
            statement.executeUpdate(DROP_INDEXED_QUERY);
            statement.executeUpdate(DROP_STATE_QUERY);
            tablesReady = false;
            ensureCacheExist(connection);
            statement.executeUpdate(CREATE_CACHE_STATE_QUERY);
            try (var insert = connection.prepareStatement(INSERT_CACHE_STATE_QUERY)) {
                insert.setString(1, builtBy);
                insert.executeUpdate();
            }
            connection.commit();
        } catch (SQLException e) {
            throw new IOException(e);
        }
    }

    private void ensureCacheStateExist(Connection connection) throws IOException {
        PreparedStatement checkPreparedStatement = null;
        PreparedStatement selectPreparedStatement = null;
        ResultSet checkStateResult = null;
        ResultSet rs = null;
        var current = false;
        try {
            connection.setAutoCommit(false);
            checkPreparedStatement = connection.prepareStatement(CHECK_STATE_QUERY);
            checkStateResult = checkPreparedStatement.executeQuery();
            if (checkStateResult.next()) {
                selectPreparedStatement = connection.prepareStatement(SELECT_CACHE_STATE_QUERY);
                rs = selectPreparedStatement.executeQuery();
                // Another version of the cache may keep no settings
                current = rs.next() && rs.getInt(VERSION) == CACHE_VERSION && builtBy.equals(rs.getString(SETTINGS));
            }
            if (!current) {
                recreateCache(connection);
            }
            connection.commit();
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            SqlDBUtils.safeClose(checkPreparedStatement);
            SqlDBUtils.safeClose(selectPreparedStatement);
            SqlDBUtils.safeClose(rs);
            SqlDBUtils.safeClose(checkStateResult);
        }
    }
}
