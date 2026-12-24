package org.openl.rules.repository.aws;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import software.amazon.awssdk.services.s3.model.S3Exception;

import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;

/**
 * Checks that {@link S3Repository} reports a request the service refuses as an {@link IOException}, the failure a
 * repository declares.
 *
 * @author Yury Molchan
 */
class S3RepositoryServiceErrorTest {

    private static final String NAME = "deploy/a.zip";
    private static final String BUCKET_PATH = "/" + FakeS3Server.BUCKET;
    private static final String OBJECT_PATH = BUCKET_PATH + "/" + NAME;

    private FakeS3Server s3;
    private Repository repository;

    @BeforeEach
    void start() throws IOException {
        s3 = new FakeS3Server();
        var settings = new HashMap<String, String>();
        settings.put("service-endpoint", s3.endpoint());
        settings.put("bucket-name", FakeS3Server.BUCKET);
        settings.put("region-name", "us-east-1");
        settings.put("access-key", "access");
        settings.put("secret-key", "secret");
        repository = new S3RepositoryFactory().create(settings::get);
        s3.listVersions(version(NAME, "v1"));
    }

    @AfterEach
    void stop() throws Exception {
        repository.close();
        s3.close();
    }

    @Test
    void aRefusedListingIsAnIOException() {
        s3.deny(BUCKET_PATH);

        assertRefused(() -> repository.list("deploy/"));
        assertRefused(() -> repository.check(NAME));
        assertRefused(() -> repository.listHistory(NAME));
    }

    @Test
    void aRefusedReadIsAnIOException() {
        s3.deny(OBJECT_PATH);

        assertRefused(() -> repository.read(NAME));
        assertRefused(() -> repository.readHistory(NAME, "v1"));
    }

    @Test
    void aRefusedChangeIsAnIOException() {
        s3.deny(OBJECT_PATH);
        var data = data(null);
        data.setSize(1);

        assertRefused(() -> repository.save(data, new ByteArrayInputStream(new byte[1])));
        assertRefused(() -> repository.delete(data));
        assertRefused(() -> repository.delete(List.of(data)));
        assertRefused(() -> repository.deleteHistory(data("v1")));
        assertRefused(() -> repository.copyHistory("deploy/b.zip", data, "v1"));
    }

    @Test
    void aVersionTheServiceDoesNotDeleteIsAnIOException() {
        s3.failDeletionOf("v1");

        var failure = assertThrows(IOException.class, () -> repository.deleteHistory(data(null)));

        assertTrue(failure.getMessage().contains("'v1'"), failure.getMessage());
    }

    private static void assertRefused(Executable call) {
        var failure = assertThrows(IOException.class, call);
        assertInstanceOf(S3Exception.class, failure.getCause());
    }

    private static FileData data(String version) {
        var data = new FileData();
        data.setName(NAME);
        data.setVersion(version);
        return data;
    }

    private static String version(String key, String versionId) {
        return "<Version><Key>" + key + "</Key><VersionId>" + versionId + "</VersionId><IsLatest>true</IsLatest>"
                + "<LastModified>2026-01-01T00:00:00.000Z</LastModified><Size>7</Size></Version>";
    }
}
