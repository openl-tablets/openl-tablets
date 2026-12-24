package org.openl.rules.repository.aws;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;

/**
 * Checks that {@link S3Repository} signs with the credentials of the environment when it is given no key, and that
 * they are closed with it.
 *
 * @author Yury Molchan
 */
class S3RepositoryCredentialsTest {

    @Test
    void theCredentialsOfTheEnvironmentAreClosedWithTheRepository() throws Exception {
        // The credentials of the environment are those of the system properties here.
        System.setProperty("aws.accessKeyId", "access");
        System.setProperty("aws.secretAccessKey", "secret");
        var credentials = spy(DefaultCredentialsProvider.builder().build());
        var builder = mock(DefaultCredentialsProvider.Builder.class);
        when(builder.build()).thenReturn(credentials);

        try (var s3 = new FakeS3Server(); var provider = mockStatic(DefaultCredentialsProvider.class)) {
            provider.when(DefaultCredentialsProvider::builder).thenReturn(builder);
            var settings = new HashMap<String, String>();
            settings.put("service-endpoint", s3.endpoint());
            settings.put("bucket-name", FakeS3Server.BUCKET);
            settings.put("region-name", "us-east-1");

            try (var repository = new S3RepositoryFactory().create(settings::get)) {
                // The requests of the start are signed with these credentials.
                assertTrue(s3.requests().stream().allMatch(request -> request.header("Authorization") != null));
                verify(credentials, never()).close();
            }

            verify(credentials, atLeastOnce()).close();
        } finally {
            System.clearProperty("aws.accessKeyId");
            System.clearProperty("aws.secretAccessKey");
        }
    }
}
