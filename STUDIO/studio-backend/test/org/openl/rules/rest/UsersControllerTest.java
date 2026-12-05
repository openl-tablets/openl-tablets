package org.openl.rules.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.context.request.RequestContextHolder;

import org.openl.rules.rest.model.ChangePasswordModel;
import org.openl.rules.rest.model.InternalPasswordModel;
import org.openl.rules.rest.model.UserCreateModel;
import org.openl.rules.rest.model.UserInfoEditModel;
import org.openl.rules.rest.model.UserProfileEditModel;
import org.openl.rules.security.SimpleUser;
import org.openl.rules.security.UserExternalFlags;
import org.openl.rules.webstudio.mail.MailSender;
import org.openl.rules.webstudio.service.AdminUsers;
import org.openl.rules.webstudio.service.ExternalGroupService;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.security.CurrentUserInfo;

/**
 * Unit tests for user data editing in {@link UsersController}.
 *
 * @author Yury Molchan
 */
@ExtendWith(MockitoExtension.class)
class UsersControllerTest {

    @Mock
    private UserManagementService userManagementService;
    @Mock
    private AdminUsers adminUsers;
    @Mock
    private CurrentUserInfo currentUserInfo;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private BeanValidationProvider validationProvider;
    @Mock
    private ExternalGroupService extGroupService;
    @Mock
    private MailSender mailSender;
    @Mock
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        RequestContextHolder.resetRequestAttributes();
    }

    private UsersController createController(String userMode) {
        return createController(userMode, false);
    }

    private UsersController createController(String userMode, boolean canCreateInternalUsers) {
        return new UsersController(userManagementService,
                canCreateInternalUsers,
                adminUsers,
                currentUserInfo,
                passwordEncoder,
                validationProvider,
                extGroupService,
                mailSender,
                null,
                userMode);
    }

    private SimpleUser dbUser(UserExternalFlags flags) {
        return SimpleUser.builder()
                .setUsername("jdoe")
                .setFirstName("John")
                .setLastName("Doe")
                .setDisplayName("John Doe")
                .setEmail("old@example.com")
                .setExternalFlags(flags)
                .build();
    }

    @Test
    void editUserProfile_updatesUserWithNewPassword() {
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        var dbUser = dbUser(UserExternalFlags.builder().build());
        when(userManagementService.getUser("jdoe")).thenReturn(dbUser);
        var controller = createController("single");

        var model = new UserProfileEditModel();
        model.setChangePassword(new ChangePasswordModel().setNewPassword("secret"));
        model.setFirstName("John").setLastName("Doe").setEmail("old@example.com").setDisplayName("John Doe");

        controller.editUserProfile(request, model);

        verify(userManagementService)
                .updateUserData("jdoe", "John", "Doe", "secret", "old@example.com", "John Doe", false);
    }

    @Test
    void editUserProfile_keepsDetailsLeftOutOfTheRequest() {
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        var dbUser = dbUser(UserExternalFlags.builder().withFeature(UserExternalFlags.Feature.EMAIL_VERIFIED).build());
        when(userManagementService.getUser("jdoe")).thenReturn(dbUser);
        var controller = createController("multi");

        controller.editUserProfile(request, new UserProfileEditModel().setChangePassword(new ChangePasswordModel()));

        verify(userManagementService)
                .updateUserData("jdoe", "John", "Doe", null, "old@example.com", "John Doe", true);
        verify(mailSender, never()).sendVerificationMail(any(), any());
    }

    @Test
    void editUserProfile_mailsTheVerificationLinkOnceTheProfileIsSaved() {
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        var dbUser = dbUser(UserExternalFlags.builder().build());
        when(userManagementService.getUser("jdoe")).thenReturn(dbUser);
        var controller = createController("multi");

        var model = new UserProfileEditModel();
        model.setEmail("new@example.com");

        controller.editUserProfile(request, model);

        var inOrder = inOrder(userManagementService, mailSender);
        inOrder.verify(userManagementService)
                .updateUserData("jdoe", "John", "Doe", null, "new@example.com", "John Doe", false);
        inOrder.verify(mailSender).sendVerificationMail(dbUser, request);
    }

    @Test
    void getUserProfile_readsTheDetailsOfTheUser() {
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        var dbUser = dbUser(UserExternalFlags.builder().build());
        when(userManagementService.getUser("jdoe")).thenReturn(dbUser);
        var controller = createController("multi");

        var profile = controller.getUserProfile();

        assertEquals("jdoe", profile.getUsername());
        assertEquals("old@example.com", profile.getEmail());
        assertEquals("John Doe", profile.getDisplayName());
        assertEquals("John", profile.getFirstName());
        assertEquals("Doe", profile.getLastName());
    }

    @Test
    void editUserInfo_updatesUserAndSendsVerificationMail() {
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        var dbUser = dbUser(UserExternalFlags.builder()
                .withFeature(UserExternalFlags.Feature.EMAIL_VERIFIED)
                .build());
        when(userManagementService.getUser("jdoe")).thenReturn(dbUser);
        var controller = createController("multi");

        var model = new UserInfoEditModel();
        model.setFirstName("John").setLastName("Doe").setEmail("new@example.com").setDisplayName("John Doe");

        controller.editUserInfo(request, model);

        verify(userManagementService)
                .updateUserData("jdoe", "John", "Doe", null, "new@example.com", "John Doe", false);
        verify(mailSender).sendVerificationMail(dbUser, request);
    }

    @Test
    void editUserInfo_keepsVerifiedEmailWhenUnchanged() {
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        var dbUser = dbUser(UserExternalFlags.builder()
                .withFeature(UserExternalFlags.Feature.EMAIL_VERIFIED)
                .build());
        when(userManagementService.getUser("jdoe")).thenReturn(dbUser);
        var controller = createController("multi");

        var model = new UserInfoEditModel();
        model.setFirstName("John").setLastName("Doe").setEmail("old@example.com").setDisplayName("John Doe");

        controller.editUserInfo(request, model);

        verify(userManagementService)
                .updateUserData("jdoe", "John", "Doe", null, "old@example.com", "John Doe", true);
        verify(mailSender, never()).sendVerificationMail(any(), any());
    }

    @Test
    void addUser_storesThePasswordOfAnInternalUser() {
        var controller = createController("multi", true);

        controller.addUser(request, newUser().setInternalPassword(new InternalPasswordModel().setPassword("secret")));

        verify(userManagementService).addUser("jdoe", "John", "Doe", "secret", "jdoe@example.com", "John Doe");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "secret")
    void addUser_storesNoPasswordWhenAnIdentityProviderKeepsIt(String password) {
        var controller = createController("oauth2");
        var internalPassword = password == null ? null : new InternalPasswordModel().setPassword(password);

        controller.addUser(request, newUser().setInternalPassword(internalPassword));

        verify(userManagementService).addUser("jdoe", "John", "Doe", null, "jdoe@example.com", "John Doe");
    }

    private static UserCreateModel newUser() {
        var user = new UserCreateModel();
        user.setUsername("jdoe");
        user.setFirstName("John");
        user.setLastName("Doe");
        user.setEmail("jdoe@example.com");
        user.setDisplayName("John Doe");
        return user;
    }

    @Test
    void getAllUsers_returnsLastLoginTime() {
        when(currentUserInfo.getUserName()).thenReturn("admin");
        var lastLoginTime = Instant.parse("2026-07-08T10:15:30Z");
        var user = SimpleUser.builder()
                .setUsername("jdoe")
                .setLastLoginTime(lastLoginTime)
                .build();
        when(userManagementService.getAllUsers()).thenReturn(List.of(user));
        var controller = createController("multi");

        var users = controller.getAllUsers();

        assertEquals(1, users.size());
        assertEquals("jdoe", users.getFirst().getUsername());
        assertEquals(lastLoginTime, users.getFirst().getLastLoginTime());
        assertNull(users.getFirst().getUserGroups());
    }
}
