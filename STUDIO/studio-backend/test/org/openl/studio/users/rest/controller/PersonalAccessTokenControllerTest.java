package org.openl.studio.users.rest.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import org.openl.studio.security.CurrentUserInfo;
import org.openl.studio.security.pat.service.PatGeneratorService;
import org.openl.studio.users.service.pat.PersonalAccessTokenService;

/**
 * The validation of a new personal access token.
 *
 * @author Yury Molchan
 */
class PersonalAccessTokenControllerTest {

    private final PatGeneratorService generatorService = mock(PatGeneratorService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new PersonalAccessTokenController(
            mock(PersonalAccessTokenService.class), generatorService, mock(CurrentUserInfo.class))).build();

    @Test
    void rejectsAnExpirationInThePast() throws Exception {
        mockMvc.perform(post("/users/personal-access-tokens").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Expired", "expiresAt": "2000-01-01T00:00:00Z"}
                        """)).andExpect(status().isBadRequest());

        verify(generatorService, never()).generateToken(anyString(), anyString(), any());
    }

    @Test
    void acceptsAnExpirationInTheFuture() throws Exception {
        mockMvc.perform(post("/users/personal-access-tokens").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Valid", "expiresAt": "2999-01-01T00:00:00Z"}
                        """)).andExpect(status().isCreated());
    }
}
