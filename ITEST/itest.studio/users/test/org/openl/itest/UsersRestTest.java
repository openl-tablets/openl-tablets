package org.openl.itest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.stream.Collectors;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;

import com.icegreen.greenmail.store.FolderException;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import org.h2.tools.Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.openl.itest.core.HttpClient;
import org.openl.itest.core.JettyServer;

class UsersRestTest {

    private static final String INSERT_EXT_GROUPS_SQL = "INSERT INTO OpenL_External_Groups (loginName, groupName) VALUES ('%s', '%s');";
    private static final String TOKEN_PARAM = "token=";
    private static final int TOKEN_LENGTH = 16;

    private static HttpClient client;
    private static GreenMail smtpServer;
    private static String mailUrl;

    private static Server h2Server;
    private static Connection h2Connection;
    private static final String DB_DUMP_FILE = "target/dump-%s.sql".formatted(System.currentTimeMillis());

    @BeforeAll
    static void setUp() throws Exception {
        h2Server = Server.createTcpServer("-tcp", "-tcpAllowOthers", "-ifNotExists");
        h2Server.start();
        var dbUrl = "jdbc:h2:" + h2Server.getURL() + "/mem:mydb";
        h2Connection = DriverManager.getConnection(dbUrl);
        h2Connection.setAutoCommit(false);

        client = JettyServer.get()
                .withInitParam("db.url", dbUrl)
                .start();

        smtpServer = new GreenMail(new ServerSetup(0, null, ServerSetup.PROTOCOL_SMTP).startTlsEnabled(false));
        smtpServer.setUser("username@email", "password");
        smtpServer.start();

        var smtp = smtpServer.getSmtp();
        mailUrl = smtp.getProtocol() + "://" + smtp.getBindTo() + ":" + smtp.getPort();

        try (var statement = h2Connection.createStatement()) {
            statement.execute("SCRIPT TO '%s'".formatted(DB_DUMP_FILE));
        }
    }

    @AfterAll
    static void tearDown() throws Exception {
        client.close();
        h2Connection.close();
        h2Server.stop();
        smtpServer.stop();
    }

    @AfterEach
    void afterEach() throws SQLException, IOException, FolderException {
        try (var statement = h2Connection.createStatement()) {
            statement.execute("DROP ALL OBJECTS DELETE FILES;");
            h2Connection.commit();

            String dump = Files.readString(Path.of(DB_DUMP_FILE), Charset.defaultCharset());
            statement.execute(dump);
            h2Connection.commit();
        }
        smtpServer.purgeEmailFromAllMailboxes();
    }

    @Test
    void smoke() {
        client.send("users-service/users-info-update.put");
        client.send("users-service/users-4.get");
        client.send("users-service/users-create-no-password.put");
        client.send("users-service/users-create.put");
        client.send("users-service/users-2.get");
        client.send("users-service/users-update.put");
        client.send("users-service/users-3.get");
        client.send("users-service/users-user.get");

        client.send("users-service/users-profile-1.get");
        client.send("users-service/users-profile-no-new-password.put");
        client.send("users-service/users-profile-update.put");
        client.send("users-service/users-profile-2.get");
        client.send("users-service/users-profile-no-settings.put");
        client.send("users-service/users-profile-3.get");
        client.send("users-service/users-profile-tree-view.put");
        client.send("users-service/users-profile-3.get");

        client.send("users-service/users-delete-1.delete");
        client.send("users-service/users-delete-2.delete");
        client.send("users-service/users-4.get");

        client.send("users-service/users-create-2.put");
    }

    /** The administrator of the settings starts without an email and a display name. */
    @Test
    void aUserWithAnIncompleteProfileIsRefused() {
        client.test("test-resources/EPBDS-17563_incomplete_profile_is_refused");
    }

    @Test
    void removedUserSettingsAreRefused() {
        client.send("users-service/users-info-update.put");
        client.test("test-resources/removed-user-settings");
    }

    @Test
    void testExternalGroups() throws SQLException {
        client.send("users-service/users-info-update.put");
        client.send("users-service/users-create-1.put");
        client.send("users-service/users-5.get");
        client.send("users-service/users/groups/external/empty.jsmith.get");

        try (var statement = h2Connection.createStatement()) {
            statement.addBatch(INSERT_EXT_GROUPS_SQL.formatted("jsmith", "GROUP_1"));
            statement.addBatch(INSERT_EXT_GROUPS_SQL.formatted("jsmith", "GROUP_2"));
            statement.addBatch(INSERT_EXT_GROUPS_SQL.formatted("jsmith", "GROUP_3"));
            statement.addBatch(INSERT_EXT_GROUPS_SQL.formatted("jsmith", "Analysts"));
            statement.addBatch(INSERT_EXT_GROUPS_SQL.formatted("jsmith", "Admiral Nelson"));

            statement.executeBatch();
            h2Connection.commit();
        }

        client.send("users-service/users/user-info.jsmith.get");
        client.send("users-service/users/groups/external/allExternal.jsmith.get");
        client.send("users-service/users/groups/external/matchedExternal.jsmith.get");
        client.send("users-service/users/groups/external/notMatchedExternal.jsmith.get");
        client.send("users-service/users-delete-1.delete");
    }

    @Test
    void testMail() throws IOException, MessagingException {
        client.send("users-service/users-info-update.put");
        client.send("users-service/mail/users-mail-config-1.get");

        var newMailConfig = new MailConfigRequest();
        newMailConfig.password = "password";
        newMailConfig.url = mailUrl;
        newMailConfig.username = "username@email";
        client.postForObject("/rest/admin/settings/mail", newMailConfig, "Authorization", "Basic YWRtaW46YWRtaW4=");
        client.send("users-service/mail/studio-settings");

        var mailConfig = client.getForObject("/rest/admin/settings/mail", MailConfigResponse.class, 200, "Authorization", "Basic YWRtaW46YWRtaW4=");
        assertTrue(mailConfig.password.secret); // password must not be exposed to the user due to security reasons
        assertEquals("username@email", mailConfig.username);
        assertEquals(mailUrl, mailConfig.url);

        var receivedMessagesCounter = 0;
        client.send("users-service/users-4.get");
        assertEquals(smtpServer.getReceivedMessages().length, receivedMessagesCounter);

        client.send("users-service/users-create.put");
        client.send("users-service/users-2.get");
        assertEquals(smtpServer.getReceivedMessages().length, ++receivedMessagesCounter);

        client.send("users-service/users-update.put");
        client.send("users-service/users-3.get");
        assertEquals(smtpServer.getReceivedMessages().length, ++receivedMessagesCounter);

        client.send("users-service/users-profile-1.get");

        client.send("users-service/users-profile-update.put");
        client.send("users-service/users-profile-2.get");
        assertEquals(smtpServer.getReceivedMessages().length, ++receivedMessagesCounter);

        client.send("users-service/users-delete-1.delete");
        client.send("users-service/users-info-change-email.put");
        assertEquals(smtpServer.getReceivedMessages().length, ++receivedMessagesCounter);
        client.send("users-service/users-info-update.put");
        client.send("users-service/users-4.get");
        assertEquals(smtpServer.getReceivedMessages().length, ++receivedMessagesCounter);

        client.send("users-service/mail/users-mail-send.post");
        assertEquals(smtpServer.getReceivedMessages().length, receivedMessagesCounter + 1);

        var message = smtpServer.getReceivedMessages()[smtpServer.getReceivedMessages().length - 1];
        assertEquals("admin@email", message.getRecipients(Message.RecipientType.TO)[0].toString());
        assertEquals("username@email", message.getFrom()[0].toString());

        var inputStreamReader = new InputStreamReader(message.getInputStream());
        var bufferedReader = new BufferedReader(inputStreamReader);
        var content = bufferedReader.lines().collect(Collectors.joining());
        var tokenStartIndex = content.indexOf(TOKEN_PARAM) + TOKEN_PARAM.length();
        var token = content.substring(tokenStartIndex, tokenStartIndex + TOKEN_LENGTH);
        client.getForObject("/rest/mail/verify/" + token, String.class, 204, "Authorization", "Basic YWRtaW46YWRtaW4=");
        inputStreamReader.close();
        bufferedReader.close();

        client.send("users-service/mail/users-mail-verified.get");

        client.send("users-service/mail/reset-mail-config");
        client.send("users-service/mail/users-mail-config-1.get");
    }

    @Test
    void creatingUserWithoutFirstNameSendsVerificationMail() throws MessagingException, IOException {
        client.send("users-service/users-info-update.put");
        var mailConfig = new MailConfigRequest();
        mailConfig.password = "password";
        mailConfig.url = mailUrl;
        mailConfig.username = "username@email";
        client.postForObject("/rest/admin/settings/mail", mailConfig, "Authorization", "Basic YWRtaW46YWRtaW4=");

        client.test("test-resources/task_EPBDS-16954");

        var messages = smtpServer.getReceivedMessages();
        assertEquals(1, messages.length);
        assertEquals("jroe@email", messages[0].getRecipients(Message.RecipientType.TO)[0].toString());
        assertTrue(messages[0].getContent().toString().contains("Hello ,"));
    }

    public static class MailConfigRequest {
        public String url;
        public String username;
        public String password;
    }

    public static class MailConfigResponse {
        public String url;
        public String username;
        public Wrapper password;
    }

    public static class Wrapper {
        public String value;
        public boolean secret;
    }
}
