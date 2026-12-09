package org.openl.rules.repository.aws;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.model.S3Exception;

import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;

/**
 * Checks that {@link S3Repository} bumps the modification marker once it has changed the bucket.
 *
 * @author Yury Molchan
 */
class S3RepositoryModificationTest {

    private static final String MARKER_PATH = "/" + FakeS3Server.BUCKET + "/.openl-settings/.modification";

    private FakeS3Server s3;

    @BeforeEach
    void startServer() throws IOException {
        s3 = new FakeS3Server();
    }

    @AfterEach
    void stopServer() {
        s3.close();
    }

    @Test
    void aBatchSaveFailingPartWayBumpsTheMarker() throws Exception {
        s3.deny(path("b"));
        try (var repository = open()) {
            var items = List.of(item("a"), item("b"), item("c"));

            assertThrows(S3Exception.class, () -> repository.save(items));
        }

        assertTrue(wasWritten(path("a")));
        assertFalse(wasWritten(path("c")));
        assertTrue(wasWritten(MARKER_PATH));
    }

    @Test
    void aBatchSaveFailingAtOnceLeavesTheMarker() throws Exception {
        s3.deny(path("a"));
        try (var repository = open()) {
            var items = List.of(item("a"), item("b"));

            assertThrows(S3Exception.class, () -> repository.save(items));
        }

        assertFalse(wasWritten(MARKER_PATH));
    }

    @Test
    void aBatchDeleteFailingPartWayBumpsTheMarker() throws Exception {
        s3.deny(path("b"));
        try (var repository = open()) {
            var files = List.of(data("a"), data("b"), data("c"));

            assertThrows(S3Exception.class, () -> repository.delete(files));
        }

        assertTrue(s3.requests("DELETE").stream().anyMatch(request -> request.path().equals(path("a"))));
        assertTrue(wasWritten(MARKER_PATH));
    }

    private boolean wasWritten(String path) {
        return s3.requests("PUT").stream().anyMatch(request -> request.path().equals(path));
    }

    private static String path(String name) {
        return "/" + FakeS3Server.BUCKET + "/deploy/" + name + ".zip";
    }

    private static FileData data(String name) {
        var data = new FileData();
        data.setName("deploy/" + name + ".zip");
        return data;
    }

    private static FileItem item(String name) {
        var content = name.getBytes(StandardCharsets.UTF_8);
        var data = data(name);
        data.setSize(content.length);
        return new FileItem(data, new ByteArrayInputStream(content));
    }

    private Repository open() {
        var settings = new HashMap<String, String>();
        settings.put("service-endpoint", s3.endpoint());
        settings.put("bucket-name", FakeS3Server.BUCKET);
        settings.put("region-name", "us-east-1");
        settings.put("access-key", "access");
        settings.put("secret-key", "secret");
        return new S3RepositoryFactory().create(settings::get);
    }
}
