package org.openl.rules.repository.db;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.UserInfo;

/**
 * A version the repository does not number names no version of a file. The history then answers as for a version it
 * does not have, instead of failing.
 */
class DBRepositoryTest {

    private static final String FILE = "project/rules.xlsx";
    private static final String COPY = "copy/rules.xlsx";
    private static final byte[] CONTENT = "content".getBytes(StandardCharsets.UTF_8);

    private final AtomicInteger rollbacks = new AtomicInteger();
    private final AtomicInteger insertsAllowed = new AtomicInteger(Integer.MAX_VALUE);
    private JdbcDBRepository repository;
    private String version;

    @BeforeEach
    void setUp() throws IOException {
        repository = new JdbcDBRepository() {
            @Override
            protected Connection createConnection() throws SQLException {
                return watched(super.createConnection());
            }
        };
        repository.setId("design");
        repository.setName("H2");
        repository.setUri("jdbc:h2:mem:" + getClass().getSimpleName() + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        repository.initialize();
        repository.save(fileData(FILE), new ByteArrayInputStream(CONTENT));
        version = repository.check(FILE).getVersion();
    }

    @AfterEach
    void tearDown() {
        repository.close();
    }

    @Test
    void check_history_finds_a_saved_version() throws IOException {
        var found = repository.checkHistory(FILE, version);

        assertNotNull(found);
        assertEquals(version, found.getVersion());
    }

    @Test
    void check_history_answers_nothing_for_a_version_that_is_not_a_number() throws IOException {
        assertNull(repository.checkHistory(FILE, "DEFAULT"));
    }

    @Test
    void check_history_answers_nothing_for_a_number_it_does_not_have() throws IOException {
        assertNull(repository.checkHistory(FILE, "999999"));
    }

    @Test
    void read_history_reads_a_saved_version() throws IOException {
        var item = repository.readHistory(FILE, version);

        assertArrayEquals(CONTENT, contentOf(item));
    }

    @Test
    void read_history_without_a_version_reads_the_file() throws IOException {
        var item = repository.readHistory(FILE, null);

        assertArrayEquals(CONTENT, contentOf(item));
    }

    @Test
    void read_history_answers_nothing_for_a_version_that_is_not_a_number() throws IOException {
        assertNull(repository.readHistory(FILE, "DEFAULT"));
    }

    @Test
    void delete_history_deletes_nothing_for_a_version_that_is_not_a_number() throws IOException {
        var data = fileData(FILE);
        data.setVersion("DEFAULT");

        assertFalse(repository.deleteHistory(data));
        assertNotNull(repository.checkHistory(FILE, version));
    }

    @Test
    void delete_history_deletes_a_saved_version() throws IOException {
        var data = fileData(FILE);
        data.setVersion(version);

        assertTrue(repository.deleteHistory(data));
        assertNull(repository.checkHistory(FILE, version));
    }

    @Test
    void copy_history_copies_a_saved_version() throws IOException {
        repository.copyHistory(FILE, fileData(COPY), version);

        assertNotNull(repository.check(COPY));
    }

    @Test
    void copy_history_rejects_a_version_that_is_not_a_number() {
        var error = assertThrows(FileNotFoundException.class,
                () -> repository.copyHistory(FILE, fileData(COPY), "DEFAULT"));

        assertEquals("The version 'DEFAULT' of the file 'project/rules.xlsx' is not found.", error.getMessage());
    }

    @Test
    void copy_history_rejects_a_number_it_does_not_have() throws IOException {
        var error = assertThrows(FileNotFoundException.class,
                () -> repository.copyHistory(FILE, fileData(COPY), "999999"));

        assertEquals("The version '999999' of the file 'project/rules.xlsx' is not found.", error.getMessage());
        assertNull(repository.check(COPY));
    }

    @Test
    void copy_history_rejects_a_file_it_does_not_have() throws IOException {
        var error = assertThrows(FileNotFoundException.class,
                () -> repository.copyHistory("missing/rules.xlsx", fileData(COPY), null));

        assertEquals("File 'missing/rules.xlsx' is not found.", error.getMessage());
        assertNull(repository.check(COPY));
    }

    @Test
    void copy_history_copies_the_last_version() throws IOException {
        repository.copyHistory(FILE, fileData(COPY), null);

        assertArrayEquals(CONTENT, contentOf(repository.read(COPY)));
    }

    @Test
    void list_takes_an_underscore_and_a_percent_literally() throws IOException {
        repository.save(fileData("a_b/x.txt"), new ByteArrayInputStream(CONTENT));
        repository.save(fileData("aXb/y.txt"), new ByteArrayInputStream(CONTENT));
        repository.save(fileData("c%d/x.txt"), new ByteArrayInputStream(CONTENT));
        repository.save(fileData("cXYd/y.txt"), new ByteArrayInputStream(CONTENT));

        assertEquals(List.of("a_b/x.txt"), namesOf(repository.list("a_b/")));
        assertEquals(List.of("c%d/x.txt"), namesOf(repository.list("c%d/")));
    }

    @Test
    void a_failed_batch_save_is_rolled_back() {
        var saved = new FileItem(fileData("batch/saved.txt"), new ByteArrayInputStream(CONTENT));
        var refused = new FileItem(fileData("batch/refused.txt"), new ByteArrayInputStream(CONTENT));
        insertsAllowed.set(1);

        assertThrows(IOException.class, () -> repository.save(List.of(saved, refused)));

        assertEquals(1, rollbacks.get());
    }

    @Test
    void a_deletion_is_recorded_with_the_author_and_the_comment_of_the_deletion() throws IOException {
        repository.save(fileData(COPY), new ByteArrayInputStream(CONTENT));

        assertTrue(repository.delete(deletionOf(FILE, "john")));
        assertTrue(repository.delete(List.of(deletionOf(COPY, "jane"))));

        assertDeletedBy("john", FILE);
        assertDeletedBy("jane", COPY);
    }

    private void assertDeletedBy(String author, String name) throws IOException {
        var deletion = repository.listHistory(name).getLast();
        assertTrue(deletion.isDeleted());
        assertEquals(author, deletion.getAuthor().getUsername());
        assertEquals("Deleted by " + author, deletion.getComment());
    }

    private static FileData deletionOf(String name, String author) {
        var data = new FileData();
        data.setName(name);
        data.setAuthor(new UserInfo(author));
        data.setComment("Deleted by " + author);
        return data;
    }

    @Test
    void a_failed_batch_delete_is_rolled_back() throws IOException {
        repository.save(fileData(COPY), new ByteArrayInputStream(CONTENT));
        insertsAllowed.set(1);

        assertThrows(IOException.class, () -> repository.delete(List.of(fileData(FILE), fileData(COPY))));

        assertEquals(1, rollbacks.get());
    }

    /** A connection that breaks while the repository is created in the database is closed all the same. */
    @Test
    void a_connection_broken_while_the_repository_is_created_is_closed() {
        var opened = new AtomicInteger();
        var closed = new AtomicInteger();
        var broken = new JdbcDBRepository() {
            @Override
            protected Connection createConnection() throws SQLException {
                var connection = super.createConnection();
                opened.incrementAndGet();
                return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{Connection.class},
                        (proxy, method, args) -> {
                            if ("close".equals(method.getName())) {
                                closed.incrementAndGet();
                            } else if ("setAutoCommit".equals(method.getName()) && Boolean.TRUE.equals(args[0])) {
                                throw new SQLException("The connection is broken.");
                            }
                            try {
                                return method.invoke(connection, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
            }
        };
        broken.setId("broken");
        broken.setName("H2");
        broken.setUri("jdbc:h2:mem:broken" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");

        broken.initialize();
        broken.close();

        assertTrue(opened.get() > 0);
        assertEquals(opened.get(), closed.get(), "Every connection opened is closed");
    }

    /**
     * The connection, counting how many times a transaction on it is rolled back, and refusing an insert once the
     * allowed inserts are made.
     */
    private Connection watched(Connection connection) {
        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if ("rollback".equals(method.getName()) && args == null) {
                        rollbacks.incrementAndGet();
                    } else if ("prepareStatement".equals(method.getName())
                            && ((String) args[0]).startsWith("insert")
                            && insertsAllowed.getAndDecrement() <= 0) {
                        throw new SQLException("The insert is refused.");
                    }
                    try {
                        return method.invoke(connection, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private static List<String> namesOf(List<FileData> files) {
        return files.stream().map(FileData::getName).toList();
    }

    private static byte[] contentOf(@Nullable FileItem item) throws IOException {
        assertNotNull(item);
        try (var stream = item.getStream()) {
            return stream.readAllBytes();
        }
    }

    private static FileData fileData(String name) {
        var data = new FileData();
        data.setName(name);
        data.setComment("comment");
        return data;
    }
}
