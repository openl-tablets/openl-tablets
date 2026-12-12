package org.openl.studio.security.pat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.openl.rules.security.standalone.dao.PersonalAccessTokenDao;
import org.openl.rules.security.standalone.persistence.PersonalAccessToken;
import org.openl.studio.security.pat.model.ExpiredPatException;
import org.openl.studio.security.pat.model.PatRefusal;
import org.openl.studio.security.pat.model.PatToken;
import org.openl.studio.security.pat.model.PatValidationResult;
import org.openl.studio.security.pat.model.UnknownPatException;

/**
 * Unit tests for {@link PatValidationServiceImpl}.
 * Tests token validation logic using mocked dependencies.
 */
@ExtendWith(MockitoExtension.class)
class PatValidationServiceImplTest {

    // Valid test tokens matching PatToken format requirements (16 char publicId, 32 char secret)
    private static final String TEST_PUBLIC_ID = "abc123DEF4567890"; // 16 Base62 chars
    private static final String TEST_SECRET = "mySecret1234567890ABCDEF012345"; // 32 Base62 chars
    private static final String TEST_PUBLIC_ID_2 = "token1ABCDEF9012"; // 16 Base62 chars
    private static final String TEST_SECRET_2 = "secret1ABCDEF90123456789012345"; // 32 Base62 chars
    private static final String TEST_PUBLIC_ID_3 = "token2GHIJK34567"; // 16 Base62 chars
    private static final String TEST_SECRET_3 = "secret2GHIJK345678901234567890"; // 32 Base62 chars
    private static final String NONEXISTENT_ID = "nonexist12345678"; // 16 Base62 chars
    private static final String WRONG_SECRET = "wrongSecret12345678901234567890"; // 32 Base62 chars
    private static final Instant FIXED_TIME = Instant.parse("2025-01-01T12:00:00Z");

    @Mock
    private PersonalAccessTokenDao tokenDao;

    private PasswordEncoder passwordEncoder;
    private PatValidationService validationService;

    @BeforeEach
    void setUp() {
        // Use real BCrypt encoder for realistic password hashing
        passwordEncoder = new BCryptPasswordEncoder(10);

        // Use fixed clock for deterministic time-based testing
        Clock clock = Clock.fixed(FIXED_TIME, ZoneId.of("UTC"));

        // Create service with mocked DAO
        validationService = new PatValidationServiceImpl(tokenDao, passwordEncoder, clock);
    }

    @Test
    void testValidate_ValidToken() {
        // Arrange
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, null);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        var patToken = new PatToken(TEST_PUBLIC_ID, TEST_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        assertTrue(result.valid());
        assertNotNull(result.token());
        assertSame(storedToken, result.token());
        assertEquals(TEST_PUBLIC_ID, result.token().getPublicId());
        assertEquals("jdoe", result.token().getLoginName());

        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID);
    }

    @Test
    void testValidate_TokenNotFound() {
        // Arrange
        when(tokenDao.getByPublicId(NONEXISTENT_ID)).thenReturn(null);

        var patToken = new PatToken(NONEXISTENT_ID, TEST_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        // Security Note: The reason is for the audit log only; the caller gets the answer of any token that is not
        // valid, so token ids cannot be enumerated.
        assertRefused(result, UnknownPatException.class, null);

        verify(tokenDao, times(1)).getByPublicId(NONEXISTENT_ID);
    }

    @Test
    void testValidate_SecretMismatch() {
        // Arrange
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, null);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        // Try to validate with different secret
        var patToken = new PatToken(TEST_PUBLIC_ID, WRONG_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        assertRefused(result, BadCredentialsException.class, "jdoe");

        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID);
    }

    @Test
    void anExpiredTokenWithAWrongSecretIsRefusedForTheSecret() {
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, FIXED_TIME.minusSeconds(3600));
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        var result = validationService.validate(new PatToken(TEST_PUBLIC_ID, WRONG_SECRET));

        assertRefused(result, BadCredentialsException.class, "jdoe");
    }

    @Test
    void leavesAFailureToReadTheTokenToTheCaller() {
        var failure = new IllegalStateException("The database is down");
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenThrow(failure);

        var token = new PatToken(TEST_PUBLIC_ID, TEST_SECRET);
        var thrown = assertThrows(IllegalStateException.class, () -> validationService.validate(token));

        assertSame(failure, thrown);
    }

    @Test
    void testValidate_ExpiredToken() {
        // Arrange
        var oneHourAgo = FIXED_TIME.minusSeconds(3600);
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, oneHourAgo);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        var patToken = new PatToken(TEST_PUBLIC_ID, TEST_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        assertFalse(result.valid());
        assertNull(result.token());

        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID);
    }

    @Test
    void testValidate_TokenWithoutExpiration() {
        // Arrange
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, null);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        var patToken = new PatToken(TEST_PUBLIC_ID, TEST_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        assertTrue(result.valid());
        assertNotNull(result.token());
        assertNull(result.token().getExpiresAt(), "Token should have no expiration");

        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID);
    }

    @Test
    void testValidate_TokenExpiresInFuture() {
        // Arrange
        var oneDayLater = FIXED_TIME.plusSeconds(86400);
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, oneDayLater);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        var patToken = new PatToken(TEST_PUBLIC_ID, TEST_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        assertTrue(result.valid());
        assertNotNull(result.token());

        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID);
    }

    @Test
    void testValidate_TokenExpiresExactlyNow() {
        // Arrange
        // Token expires at exactly the current time (boundary condition)
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, FIXED_TIME);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        var patToken = new PatToken(TEST_PUBLIC_ID, TEST_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        // Implementation uses isBefore(), so token expiring exactly at current time is still valid
        assertTrue(result.valid());
        assertNotNull(result.token());

        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID);
    }

    @Test
    void testValidate_TokenJustExpired() {
        // Arrange
        var justExpired = FIXED_TIME.minusMillis(1);
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, justExpired);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        var patToken = new PatToken(TEST_PUBLIC_ID, TEST_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        assertFalse(result.valid());
        assertNull(result.token());

        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID);
    }

    @Test
    void testValidate_MultipleTokens() {
        // Arrange
        var token1 = createToken(TEST_PUBLIC_ID_2, "jdoe", TEST_SECRET_2, null);
        var token2 = createToken(TEST_PUBLIC_ID_3, "jsmith", TEST_SECRET_3, null);

        when(tokenDao.getByPublicId(TEST_PUBLIC_ID_2)).thenReturn(token1);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID_3)).thenReturn(token2);

        // Act & Assert - validate jdoe's token
        var result1 = validationService.validate(new PatToken(TEST_PUBLIC_ID_2, TEST_SECRET_2));
        assertTrue(result1.valid());
        assertEquals("jdoe", result1.token().getLoginName());

        // Act & Assert - validate jsmith's token
        var result2 = validationService.validate(new PatToken(TEST_PUBLIC_ID_3, TEST_SECRET_3));
        assertTrue(result2.valid());
        assertEquals("jsmith", result2.token().getLoginName());

        // Act & Assert - wrong secret for jdoe
        var result3 = validationService.validate(new PatToken(TEST_PUBLIC_ID_2, TEST_SECRET_3));
        assertFalse(result3.valid());

        verify(tokenDao, times(2)).getByPublicId(TEST_PUBLIC_ID_2);
        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID_3);
    }

    @Test
    void testValidate_CaseSensitiveSecret() {
        // Arrange - Test that secrets are case-sensitive
        var caseSensitiveSecret = "MySecretABC123456789012345678XY"; // 32 chars
        var wrongCaseSecret = "mysecretabc123456789012345678xy"; // same but lowercase

        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", caseSensitiveSecret, null);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        // Act & Assert - exact match
        var result1 = validationService.validate(new PatToken(TEST_PUBLIC_ID, caseSensitiveSecret));
        assertTrue(result1.valid());

        // Act & Assert - wrong case
        var result2 = validationService.validate(new PatToken(TEST_PUBLIC_ID, wrongCaseSecret));
        assertFalse(result2.valid());

        verify(tokenDao, times(2)).getByPublicId(TEST_PUBLIC_ID);
    }

    @Test
    void testValidate_ExpiredTokenWithCorrectSecret() {
        // Arrange
        // Even though secret is correct, token should be rejected if expired
        var oneHourAgo = FIXED_TIME.minusSeconds(3600);
        var storedToken = createToken(TEST_PUBLIC_ID, "jdoe", TEST_SECRET, oneHourAgo);
        when(tokenDao.getByPublicId(TEST_PUBLIC_ID)).thenReturn(storedToken);

        var patToken = new PatToken(TEST_PUBLIC_ID, TEST_SECRET);

        // Act
        var result = validationService.validate(patToken);

        // Assert
        assertRefused(result, ExpiredPatException.class, "jdoe");

        verify(tokenDao, times(1)).getByPublicId(TEST_PUBLIC_ID);
    }

    private static void assertRefused(PatValidationResult result, Class<?> reason, String owner) {
        assertFalse(result.valid());
        assertNull(result.token());
        var refusal = assertInstanceOf(PatRefusal.class, result.refusal());
        assertEquals(reason, refusal.reason().getClass());
        assertEquals(owner, refusal.owner());
    }

    /**
     * Helper method to create a PersonalAccessToken with encoded secret.
     */
    private PersonalAccessToken createToken(String publicId, String loginName, String secret, Instant expiresAt) {
        var token = new PersonalAccessToken();
        token.setPublicId(publicId);
        token.setSecretHash(passwordEncoder.encode(secret));
        token.setLoginName(loginName);
        token.setName("Token " + publicId);
        token.setCreatedAt(FIXED_TIME);
        token.setExpiresAt(expiresAt);
        return token;
    }
}
