package org.openl.rules.webstudio.web.repository.cache;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Date;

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
    private static final int CACHE_VERSION = 5;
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

    private static final String STATE_TABLE_NAME = "CACHE_STATE";
    private static final String STATE = "state";

    private static final String CREATE_CACHE_STATE_QUERY = "CREATE TABLE IF NOT EXISTS " + STATE_TABLE_NAME + "(" + STATE + " BOOL," + VERSION + " INT)";
    private static final String INSERT_CACHE_STATE_QUERY = "INSERT INTO  " + STATE_TABLE_NAME + "(" + STATE + "," + VERSION + ") VALUES (FALSE, " + CACHE_VERSION + ")";
    private static final String UPDATE_CACHE_STATE_QUERY = "UPDATE " + STATE_TABLE_NAME + " SET " + STATE + " = ?";
    private static final String SELECT_CACHE_STATE_QUERY = "SELECT * FROM " + STATE_TABLE_NAME;
    private static final String DROP_STATE_QUERY = "DROP TABLE IF EXISTS " + STATE_TABLE_NAME;
    private static final String CHECK_STATE_QUERY = "SELECT * FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME ='" + STATE_TABLE_NAME + "'";

    /** Whether the table of the hashes and its indexes were created since the cache was last created anew. */
    private volatile boolean hashesReady;

    public ProjectVersionH2CacheDB() {
        super(CACHE_NAME);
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
     * Creates the table of the hashes, with the indexes its lookups need, once: every version indexed looks its hash
     * up, so a lookup that reads the whole table makes indexing a repository quadratic in its versions.
     */
    private void ensureCacheExist(Connection connection) throws IOException {
        if (hashesReady) {
            return;
        }
        try (var statement = connection.createStatement()) {
            statement.executeUpdate(CREATE_QUERY);
            statement.executeUpdate(CREATE_VERSION_INDEX_QUERY);
            statement.executeUpdate(CREATE_HASH_INDEX_QUERY);
            connection.commit();
        } catch (SQLException e) {
            throw new IOException(e);
        }
        hashesReady = true;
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
        PreparedStatement insertPreparedStatement = null;
        PreparedStatement dropQueryPreparedStatement = null;
        PreparedStatement dropStatePreparedStatement = null;
        PreparedStatement createPreparedStatement = null;
        try {
            dropQueryPreparedStatement = connection.prepareStatement(DROP_QUERY);
            dropQueryPreparedStatement.execute();
            dropStatePreparedStatement = connection.prepareStatement(DROP_STATE_QUERY);
            dropStatePreparedStatement.execute();
            hashesReady = false;
            ensureCacheExist(connection);
            createPreparedStatement = connection.prepareStatement(CREATE_CACHE_STATE_QUERY);
            createPreparedStatement.executeUpdate();
            insertPreparedStatement = connection.prepareStatement(INSERT_CACHE_STATE_QUERY);
            insertPreparedStatement.executeUpdate();
            connection.commit();
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            SqlDBUtils.safeClose(insertPreparedStatement);
            SqlDBUtils.safeClose(dropQueryPreparedStatement);
            SqlDBUtils.safeClose(dropStatePreparedStatement);
            SqlDBUtils.safeClose(createPreparedStatement);
        }
    }

    private void ensureCacheStateExist(Connection connection) throws IOException {
        PreparedStatement checkPreparedStatement = null;
        PreparedStatement selectPreparedStatement = null;
        PreparedStatement insertPreparedStatement = null;
        ResultSet checkStateResult = null;
        ResultSet rs = null;
        var state = 0;
        try {
            connection.setAutoCommit(false);
            checkPreparedStatement = connection.prepareStatement(CHECK_STATE_QUERY);
            checkStateResult = checkPreparedStatement.executeQuery();
            if (checkStateResult.next()) {
                selectPreparedStatement = connection.prepareStatement(SELECT_CACHE_STATE_QUERY);
                rs = selectPreparedStatement.executeQuery();
                while (rs.next()) {
                    state = rs.getInt(VERSION);
                }
                if (state == 0) {
                    insertPreparedStatement = connection.prepareStatement(INSERT_CACHE_STATE_QUERY);
                    insertPreparedStatement.executeUpdate();
                } else if (state != CACHE_VERSION) {
                    recreateCache(connection);
                }
            } else {
                recreateCache(connection);
            }
            connection.commit();
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            SqlDBUtils.safeClose(checkPreparedStatement);
            SqlDBUtils.safeClose(selectPreparedStatement);
            SqlDBUtils.safeClose(insertPreparedStatement);
            SqlDBUtils.safeClose(rs);
            SqlDBUtils.safeClose(checkStateResult);
        }
    }
}
