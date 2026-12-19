package org.openl.studio.settings.converter;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

/**
 * Answers a secret setting without its value, and the same for a comparison of a request on the server only.
 */
class SettingValueWrapperSerializerTest {

    private final ObjectMapper mapper = JsonMapper.builder()
            .defaultPropertyInclusion(JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.NON_NULL))
            .build();

    static final class Settings {
        private final String password;
        private final String login;

        Settings(String password, String login) {
            this.password = password;
            this.login = login;
        }

        @SettingPropertyName(value = "test.serializer.password", secret = true)
        public String getPassword() {
            return password;
        }

        @SettingPropertyName("test.serializer.login")
        public String getLogin() {
            return login;
        }
    }

    @Test
    void answersASecretSettingWithoutItsValue() throws Exception {
        var json = mapper.writeValueAsString(new Settings("p@ss", "admin"));

        assertEquals("{\"password\":{\"secret\":true},\"login\":\"admin\"}", json);
    }

    @Test
    void answersAnEmptySecretSettingAsItIs() throws Exception {
        assertEquals("{\"password\":\"\",\"login\":\"admin\"}", mapper.writeValueAsString(new Settings("", "admin")));
        assertEquals("{\"login\":\"admin\"}", mapper.writeValueAsString(new Settings(null, "admin")));
    }

    @Test
    void writesTheValueOfASecretSettingForAComparisonOnTheServer() throws Exception {
        var answer = ReadOnlySettings.answerOf(mapper, new Settings("p@ss", "admin"));

        assertEquals("p@ss", answer.get("password").asText());
        assertEquals("admin", answer.get("login").asText());
    }
}
