package org.openl.rules.repository.aws;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;

/**
 * How {@link S3Repository} finds the versions of an object among the versions the bucket lists.
 *
 * @author Yury Molchan
 */
class S3RepositoryVersionsTest {

    private static final String NAME = "deploy/a.zip";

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
        // An object whose name starts with the name looked for is listed first, but is another object
        s3.listVersions(version(NAME + ".bak", "b1", true, "2026-01-04")
                + version(NAME, "v2", true, "2026-01-02")
                + version(NAME, "v1", false, "2026-01-01")
                + "<DeleteMarker><Key>" + NAME + "</Key><VersionId>d1</VersionId><IsLatest>false</IsLatest>"
                + "<LastModified>2026-01-03T00:00:00.000Z</LastModified></DeleteMarker>");
    }

    @AfterEach
    void stop() throws Exception {
        repository.close();
        s3.close();
    }

    @Test
    void checkFindsTheLatestVersionOfTheObject() throws IOException {
        var data = repository.check(NAME);

        assertNotNull(data);
        assertEquals(NAME, data.getName());
        assertEquals("v2", data.getVersion());
        assertFalse(data.isDeleted());
    }

    @Test
    void checkFindsADeletedObject() throws IOException {
        s3.listVersions("<DeleteMarker><Key>" + NAME + "</Key><VersionId>d1</VersionId><IsLatest>true</IsLatest>"
                + "<LastModified>2026-01-03T00:00:00.000Z</LastModified></DeleteMarker>");

        var data = repository.check(NAME);

        assertNotNull(data);
        assertTrue(data.isDeleted());
        assertNull(repository.read(NAME));
    }

    @Test
    void checkOfAnUnknownObjectFindsNothing() throws IOException {
        assertNull(repository.check("deploy/b.zip"));
    }

    @Test
    void checkHistoryFindsTheVersionAsked() throws IOException {
        assertEquals("v1", repository.checkHistory(NAME, "v1").getVersion());
        assertTrue(repository.checkHistory(NAME, "d1").isDeleted());
        assertNull(repository.checkHistory(NAME, "b1"));
        assertNull(repository.checkHistory(NAME, "unknown"));
    }

    @Test
    void readHistoryReadsTheVersionAskedListingTheVersionsOnce() throws IOException {
        var listings = s3.requests("GET").size();

        var item = repository.readHistory(NAME, "v1");

        assertNotNull(item);
        assertEquals("v1", item.getData().getVersion());
        try (var stream = item.getStream()) {
            assertEquals(FakeS3Server.CONTENT, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
        var gets = s3.requests("GET").subList(listings, s3.requests("GET").size());
        assertEquals(1, gets.stream().filter(request -> request.query().contains("versions")).count());
        assertTrue(gets.stream().anyMatch(request -> request.query().contains("versionId=v1")));
    }

    @Test
    void readReadsTheContentOfTheVersionItDescribes() throws IOException {
        var listings = s3.requests("GET").size();

        var item = repository.read(NAME);

        assertNotNull(item);
        assertEquals("v2", item.getData().getVersion());
        try (var stream = item.getStream()) {
            assertEquals(FakeS3Server.CONTENT, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
        // A version saved between the listing and the read must not be read under the data of the version listed
        var gets = s3.requests("GET").subList(listings, s3.requests("GET").size());
        assertTrue(gets.stream().anyMatch(request -> request.query().contains("versionId=v2")));
    }

    @Test
    void readHistoryOfADeletionReadsNothing() throws IOException {
        assertNull(repository.readHistory(NAME, "d1"));
        assertNull(repository.readHistory(NAME, "unknown"));
    }

    @Test
    void listHistoryListsTheVersionsAndTheDeletionsOfTheObjectInTheirOrder() throws IOException {
        var history = repository.listHistory(NAME);

        assertEquals(List.of("v1", "v2", "d1"), history.stream().map(FileData::getVersion).toList());
    }

    private static String version(String key, String versionId, boolean latest, String date) {
        return "<Version><Key>" + key + "</Key><VersionId>" + versionId + "</VersionId><IsLatest>" + latest
                + "</IsLatest><LastModified>" + date + "T00:00:00.000Z</LastModified><ETag>\"etag\"</ETag>"
                + "<Size>7</Size></Version>";
    }
}
