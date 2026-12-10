package org.openl.rules.repository.aws;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import org.openl.rules.repository.api.UserInfo;
import org.openl.util.StringTool;

class LazyFileDataTest {

    private final S3Client s3 = mock(S3Client.class);

    @Test
    void readsTheAuthorAndTheCommentOfTheVersionOnceWhenAskedFor() {
        answer(Map.of(LazyFileData.METADATA_AUTHOR, "John%20Smith",
                LazyFileData.METADATA_COMMENT, "Fix%20the%20rates%3A%20%E2%82%AC%2050%25"));
        var data = fileData();

        verifyNoInteractions(s3);
        assertEquals("John Smith", data.getAuthor().getName());
        assertEquals("Fix the rates: € 50%", data.getComment());
        assertEquals("John Smith", data.getAuthor().getName());

        var request = ArgumentCaptor.forClass(HeadObjectRequest.class);
        verify(s3).headObject(request.capture());
        assertEquals("openl", request.getValue().bucket());
        assertEquals("DESIGN/rules/Bank Rating.zip", request.getValue().key());
        assertEquals("v42", request.getValue().versionId());
    }

    @Test
    void hasNoCommentAndNoAuthorNameWhenTheFileHasNoMetadata() {
        answer(Map.of());
        var data = fileData();

        assertNull(data.getComment());
        assertNull(data.getAuthor().getName());
    }

    @Test
    void keepsTheAuthorAndTheCommentSetWithoutAskingTheStorage() {
        var data = fileData();

        data.setAuthor(new UserInfo("jane"));
        data.setComment("Saved");

        assertEquals("jane", data.getAuthor().getName());
        assertEquals("Saved", data.getComment());
        verifyNoInteractions(s3);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "John Smith | John%20Smith",
            "a+b | a%2Bb",
            "Ünïcode € | %C3%9Cn%C3%AFcode%20%E2%82%AC"})
    void writesAMetadataValueTheStorageAccepts(String value, String encoded) {
        assertEquals(encoded, StringTool.encodeURL(value));
        assertEquals(value, StringTool.decodeURL(encoded));
    }

    @Test
    void writesALineBreakOfACommentAsAnEscape() {
        assertEquals("first%0Asecond", StringTool.encodeURL("first\nsecond"));
        assertEquals("first\nsecond", StringTool.decodeURL("first%0Asecond"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void keepsABlankValueAsItIs(String blank) {
        assertEquals(blank, StringTool.encodeURL(blank));
        assertEquals(blank, StringTool.decodeURL(blank));
        assertNull(StringTool.encodeURL(null));
        assertNull(StringTool.decodeURL(null));
    }

    private void answer(Map<String, String> metadata) {
        when(s3.headObject(any(HeadObjectRequest.class)))
                .thenReturn(HeadObjectResponse.builder().metadata(metadata).build());
    }

    private LazyFileData fileData() {
        var data = new LazyFileData(s3, "openl");
        data.setName("DESIGN/rules/Bank Rating.zip");
        data.setVersion("v42");
        return data;
    }
}
