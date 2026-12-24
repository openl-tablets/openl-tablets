package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.maven.settings.Server;
import org.apache.maven.settings.building.DefaultSettingsProblem;
import org.apache.maven.settings.building.SettingsProblem;
import org.apache.maven.settings.crypto.SettingsDecrypter;
import org.apache.maven.settings.crypto.SettingsDecryptionResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Covers how {@link DeployMojo} chooses the archive to deploy: the deployment archive wins over the project's own
 * archive, and a single archive named after the build, the tests aside, is deployed otherwise. Covers also the
 * password of the server, which {@code settings.xml} may hold encrypted.
 *
 * @author Yury Molchan
 */
class DeployMojoTest {

    private static final String FINAL_NAME = "demo-1.0";

    @TempDir
    Path target;

    @Test
    void deploysTheDeploymentArchiveNextToTheProjectArchive() throws IOException {
        touch(FINAL_NAME + ".zip");
        var deployment = touch(FINAL_NAME + "-deployment.zip");

        assertEquals(deployment.toFile(), DeployMojo.findZipFile(target.toFile(), FINAL_NAME));
    }

    @Test
    void deploysTheProjectArchiveNextToTheTestsArchive() throws IOException {
        var archive = touch(FINAL_NAME + ".zip");
        touch(FINAL_NAME + "-tests.zip");

        assertEquals(archive.toFile(), DeployMojo.findZipFile(target.toFile(), FINAL_NAME));
    }

    @Test
    void deploysTheOnlyArchiveNamedAfterTheBuild() throws IOException {
        var archive = touch(FINAL_NAME + "-rules.zip");
        touch("other-1.0.zip");
        touch(FINAL_NAME + ".jar");

        assertEquals(archive.toFile(), DeployMojo.findZipFile(target.toFile(), FINAL_NAME));
    }

    @Test
    void refusesNoArchiveOrSeveralOnes() throws IOException {
        var folder = target.toFile();
        assertThrows(IllegalStateException.class, () -> DeployMojo.findZipFile(folder, FINAL_NAME));

        touch(FINAL_NAME + ".zip");
        touch(FINAL_NAME + "-rules.zip");
        assertThrows(IllegalStateException.class, () -> DeployMojo.findZipFile(folder, FINAL_NAME));
    }

    @Test
    void signsInWithTheDecryptedPasswordOfTheServer() {
        var encrypted = server("{COQLCE6DU6GtcS5P=}");
        var plain = server("secret");

        var server = DeployMojo.decrypted(encrypted, decrypter(encrypted, plain, List.of()));

        assertEquals("secret", server.getPassword());
    }

    @Test
    void keepsAPasswordDecryptedWithAWarning() {
        var plain = server("secret");
        var warning = new DefaultSettingsProblem("deprecated cipher",
                SettingsProblem.Severity.WARNING,
                "",
                -1,
                -1,
                null);

        assertEquals("secret", DeployMojo.decrypted(plain, decrypter(plain, plain, List.of(warning))).getPassword());
    }

    @Test
    void refusesAPasswordThatCannotBeDecrypted() {
        var encrypted = server("{COQLCE6DU6GtcS5P=}");
        var problem = new DefaultSettingsProblem("no master password",
                SettingsProblem.Severity.ERROR,
                "",
                -1,
                -1,
                null);
        var decrypter = decrypter(encrypted, encrypted, List.of(problem));

        var error = assertThrows(IllegalStateException.class, () -> DeployMojo.decrypted(encrypted, decrypter));

        assertEquals("Failed to decrypt the password of the server production: no master password", error.getMessage());
    }

    private static Server server(String password) {
        var server = new Server();
        server.setId("production");
        server.setPassword(password);
        return server;
    }

    /** A decrypter that answers the given server and problems for the server it is asked to decrypt. */
    private static SettingsDecrypter decrypter(Server asked, Server answered, List<SettingsProblem> problems) {
        var result = mock(SettingsDecryptionResult.class);
        when(result.getServer()).thenReturn(answered);
        when(result.getProblems()).thenReturn(problems);
        return request -> request.getServers().equals(List.of(asked)) ? result : null;
    }

    private Path touch(String name) throws IOException {
        return Files.writeString(target.resolve(name), "stub");
    }
}
