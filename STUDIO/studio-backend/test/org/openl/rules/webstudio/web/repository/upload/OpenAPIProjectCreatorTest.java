package org.openl.rules.webstudio.web.repository.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.openl.CompiledOpenClass;
import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.common.ProjectException;
import org.openl.rules.lock.LockInfo;
import org.openl.rules.project.abstraction.LockEngine;
import org.openl.rules.project.instantiation.RulesInstantiationException;
import org.openl.rules.project.instantiation.RulesInstantiationStrategy;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.validation.openapi.OpenApiProjectValidator;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.file.FileSystemRepository;
import org.openl.rules.webstudio.web.repository.project.ProjectFile;
import org.openl.rules.workspace.WorkspaceUserImpl;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.util.StringUtils;

class OpenAPIProjectCreatorTest {

    private final Logger log = LoggerFactory.getLogger("OpenAPI Project Creator Test");

    private static final Set<String> OPENAPI_EXTS = Stream.of(".json", ".yaml", ".yml").collect(Collectors.toSet());
    private static final String REPO_ID = UUID.randomUUID().toString();
    private static final String DEFAULT_COMMENT = "";
    private static final String MOCK_MODEL_NAME = "Models";
    private static final String MOCK_MODEL_PATH = "rules/%s.xlsx".formatted(MOCK_MODEL_NAME);
    private static final String MOCK_ALGORITHM_NAME = "Algorithms";
    private static final String MOCK_ALGORITHM_PATH = "rules/%s.xlsx".formatted(MOCK_ALGORITHM_NAME);
    private static final String DIR = "test-resources/openapi/functionality";
    private static final String OPENAPI_OUT = System.getProperty("openapi.output.dir");
    private static final Pattern LINE_SEPARATOR_PATTERN = Pattern.compile("\\R");

    private UserWorkspace userWorkspaceMock;
    private FileSystemRepository tempRepo;
    private Locale defaultLocale;
    private TimeZone defaultTimeZone;

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(defaultLocale);
        TimeZone.setDefault(defaultTimeZone);
    }

    @BeforeEach
    void setUp() {
        defaultLocale = Locale.getDefault();
        defaultTimeZone = TimeZone.getDefault();
        Locale.setDefault(Locale.US);
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        tempRepo = new FileSystemRepository();
        tempRepo.setUri(OPENAPI_OUT);
        tempRepo.initialize();

        userWorkspaceMock = mock(UserWorkspace.class);
        DesignTimeRepository designTimeRepoMock = mock(DesignTimeRepository.class);

        when(designTimeRepoMock.getRulesLocation()).thenReturn("");
        when(designTimeRepoMock.getRepository(REPO_ID)).thenReturn(tempRepo);

        when(userWorkspaceMock.getDesignTimeRepository()).thenReturn(designTimeRepoMock);
        when(userWorkspaceMock.getUser()).thenReturn(new WorkspaceUserImpl("USER_MOCK",
                username -> new UserInfo("USER_MOCK", "USER_MOCK@email", "USER MOCK")));
        LockEngine lockEngine = mock(LockEngine.class);
        when(lockEngine.tryLock(nullable(String.class), nullable(String.class), nullable(String.class), nullable(String.class))).thenReturn(true);
        when(lockEngine.getLockInfo(nullable(String.class), nullable(String.class), nullable(String.class))).thenReturn(LockInfo.NO_LOCK);

        when(userWorkspaceMock.getProjectsLockEngine()).thenAnswer(x -> lockEngine);
    }

    @Test
    void testAll() {
        assertFalse(run(DIR), "Test is failed.");
    }

    @Test
    void normalizesYmlFileName() throws Exception {
        var source = Path.of(DIR, "EPBDS-11041-openapiDateTime.yaml");
        var projectFile = new ProjectFile("custom-schema.yml", Files.newInputStream(source));

        var projectFolderPath = createProject("yml-schema", projectFile);

        assertOpenAPIFile(projectFolderPath, "openapi.yaml");
        assertFalse(Files.exists(projectFolderPath.resolve("custom-schema.yml")));
    }

    @Test
    void refusesAModulePathANameCannotHave() throws Exception {
        var source = Path.of(DIR, "EPBDS-11041-openapiDateTime.yaml");
        var projectFile = new ProjectFile("openapi.yaml", Files.newInputStream(source));
        var projectCreator = new OpenAPIProjectCreator(tempRepo,
                projectFile,
                "invalid-module-path",
                "invalid-module-path",
                userWorkspaceMock,
                DEFAULT_COMMENT,
                "rules/Mod?els.xlsx",
                MOCK_ALGORITHM_PATH,
                MOCK_MODEL_NAME,
                MOCK_ALGORITHM_NAME,
                Map.of());
        try {
            var refused = assertThrows(BadRequestException.class, projectCreator::createRulesProject);

            assertEquals("openl.error.400.project.file.name.invalid.message", refused.getErrorCode());
            assertEquals("Mod?els.xlsx", refused.getArgs()[0]);
        } finally {
            projectCreator.destroy();
        }
    }

    @Test
    void keepsTheReasonABrokenFileIsRefused() throws Exception {
        var projectFile = new ProjectFile("openapi.json",
                new ByteArrayInputStream("{\"openapi\": \"3.0.1\", \"paths\": ".getBytes(StandardCharsets.UTF_8)));
        var projectCreator = new OpenAPIProjectCreator(tempRepo,
                projectFile,
                "broken",
                "broken",
                userWorkspaceMock,
                DEFAULT_COMMENT,
                MOCK_MODEL_PATH,
                MOCK_ALGORITHM_PATH,
                MOCK_MODEL_NAME,
                MOCK_ALGORITHM_NAME,
                Map.of());
        try {
            Throwable reason = assertThrows(ProjectException.class, projectCreator::createRulesProject);
            while (reason.getCause() != null) {
                reason = reason.getCause();
            }

            assertEquals("Error creating the project, uploaded file has invalid structure.", reason.getMessage());
        } finally {
            projectCreator.destroy();
        }
    }

    @Test
    void namesTheReferenceAnUploadedFileIsRefusedFor() throws Exception {
        var projectFile = new ProjectFile("openapi.json", new ByteArrayInputStream("""
                {"openapi": "3.0.1", "info": {"title": "t", "version": "1"}, "paths": {"/a": {"post": {
                "requestBody": {"content": {"application/json": {"schema": {"$ref": "../other/openapi.json"}}}},
                "responses": {"200": {"description": "ok"}}}}}}""".getBytes(StandardCharsets.UTF_8)));
        var projectCreator = new OpenAPIProjectCreator(tempRepo,
                projectFile,
                "refused",
                "refused",
                userWorkspaceMock,
                DEFAULT_COMMENT,
                MOCK_MODEL_PATH,
                MOCK_ALGORITHM_PATH,
                MOCK_MODEL_NAME,
                MOCK_ALGORITHM_NAME,
                Map.of());
        try {
            var refused = assertThrows(ConflictException.class, projectCreator::createRulesProject);

            // Answered as it is, not as a general failure to create a project.
            assertEquals("openl.error.409.projects.openapi.import-refused.message", refused.getErrorCode());
            var reason = (String) refused.getArgs()[0];
            assertTrue(reason.startsWith("The reference '../other/openapi.json' in '"), reason);
            assertTrue(reason.endsWith("' is refused: it leads outside the project."), reason);
        } finally {
            projectCreator.destroy();
        }
    }

    @Test
    void rejectsFileWithoutExtension() {
        var projectFile = new ProjectFile("schema", new ByteArrayInputStream(new byte[0]));
        try {
            var exception = assertThrows(OpenAPIProjectException.class,
                    () -> new OpenAPIProjectCreator(tempRepo,
                            projectFile,
                            "schema",
                            "schema",
                            userWorkspaceMock,
                            DEFAULT_COMMENT,
                            MOCK_MODEL_PATH,
                            MOCK_ALGORITHM_PATH,
                            MOCK_MODEL_NAME,
                            MOCK_ALGORITHM_NAME,
                            Map.of()));
            assertEquals("Unsupported OpenAPI file extension.", exception.getMessage());
        } finally {
            projectFile.destroy();
        }
    }

    protected CompiledOpenClass validate(CompiledOpenClass compiledOpenClass,
                                         ProjectDescriptor projectDescriptor,
                                         RulesInstantiationStrategy rulesInstantiationStrategy) {
        try {
            var openApiProjectValidator = new OpenApiProjectValidator();
            return openApiProjectValidator.validate(projectDescriptor, rulesInstantiationStrategy);
        } catch (RulesInstantiationException e) {
            return compiledOpenClass;
        }
    }

    private boolean run(String path) {
        log.info(">>> Compiling rules and running tests from the directory '{}'...", path);

        var testsFailed = false;
        final var testsDir = new File(path);

        if (!testsDir.exists()) {
            log.warn("Test folder is not found.");
            return false;
        }
        var files = testsDir.listFiles();
        if (files == null) {
            log.warn("Test folder is not found.");
            return false;
        }

        for (File file : files) {
            var messagesCount = 0;
            final var startTime = System.nanoTime();
            var sourceFile = file.getName();
            CompiledOpenClass compiledOpenClass;
            if (file.isFile() && OPENAPI_EXTS.stream().anyMatch(sourceFile::endsWith)) {
                try {
                    var out = new ByteArrayOutputStream();
                    Files.copy(file.toPath(), out);

                    // The stream-based file mirrors the REST upload path, which has no temporary file upfront.
                    var projectFile = new ProjectFile(sourceFile, new ByteArrayInputStream(out.toByteArray()));

                    Path projectFolderPath = createProject(sourceFile, projectFile);
                    assertDefaultProjectLayout(projectFolderPath, sourceFile);
                    var engineFactoryBuilder = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>();
                    engineFactoryBuilder.setExecutionMode(false);
                    engineFactoryBuilder.setProject(projectFolderPath.toAbsolutePath().toFile().getPath());
                    SimpleProjectEngineFactory<Object> engineFactory = engineFactoryBuilder.build();
                    compiledOpenClass = engineFactory.getCompiledOpenClass();
                    compiledOpenClass = validate(compiledOpenClass,
                            engineFactory.getProjectDescriptor(),
                            engineFactory.getRulesInstantiationStrategy());
                } catch (Exception e) {
                    error(messagesCount, startTime, sourceFile, "Compilation fails.", e);
                    testsFailed = true;
                    continue;
                }

            } else {
                // Skip not a project files
                continue;
            }

            var success = true;

            // Check messages
            var msgFile = new File(testsDir, sourceFile + ".msg.txt");
            var expectedMessages = new ArrayList<String>();
            if (msgFile.exists()) {
                try (var input = new FileInputStream(msgFile)) {
                    var content = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                    LINE_SEPARATOR_PATTERN.splitAsStream(content)
                            .filter(StringUtils::isNotBlank)
                            .map(String::trim)
                            .forEach(expectedMessages::add);
                } catch (IOException exc) {
                    error(messagesCount++,
                            startTime,
                            sourceFile,
                            "Failed to read the message file '{}'.",
                            msgFile,
                            exc);
                }

                var unexpectedMessages = new LinkedHashSet<OpenLMessage>();
                var restMessages = new ArrayList<>(expectedMessages);
                for (OpenLMessage msg : compiledOpenClass.getAllMessages()) {
                    var actual = msg.getSeverity() + ": " + msg.getSummary();
                    if (msg.getSeverity().equals(Severity.ERROR)) {
                        success = false;
                    }
                    Iterator<String> itr = restMessages.iterator();
                    var found = false;
                    while (itr.hasNext()) {
                        if (actual.contains(itr.next())) {
                            itr.remove();
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        unexpectedMessages.add(msg);
                    }
                }
                if (!unexpectedMessages.isEmpty()) {
                    success = false;
                    error(messagesCount++, startTime, sourceFile, "  UNEXPECTED messages:");
                    for (OpenLMessage msg : unexpectedMessages) {
                        error(messagesCount++,
                                startTime,
                                sourceFile,
                                "   {}: {}    at {}",
                                msg.getSeverity(),
                                msg.getSummary(),
                                msg.getSourceLocation());
                    }
                }
                if (!restMessages.isEmpty()) {
                    success = false;
                    error(messagesCount++, startTime, sourceFile, "  MISSED messages:");
                    for (String msg : restMessages) {
                        error(messagesCount++, startTime, sourceFile, "   {}", msg);
                    }
                }
            }

            // Check compilation
            if (success && compiledOpenClass.hasErrors()) {
                for (OpenLMessage msg : compiledOpenClass.getAllMessages()) {
                    error(messagesCount++,
                            startTime,
                            sourceFile,
                            "   {}: {}    at {}",
                            msg.getSeverity(),
                            msg.getSummary(),
                            msg.getSourceLocation());
                }
            }

            // Output
            if (messagesCount != 0) {
                testsFailed = true;
            } else {
                ok(startTime, sourceFile);
            }
        }
        return testsFailed;
    }

    private Path createProject(String projectName, ProjectFile projectFile) throws ProjectException {
        OpenAPIProjectCreator projectCreator = null;
        try {
            projectCreator = new OpenAPIProjectCreator(tempRepo,
                    projectFile,
                    projectName,
                    projectName,
                    userWorkspaceMock,
                    DEFAULT_COMMENT,
                    MOCK_MODEL_PATH,
                    MOCK_ALGORITHM_PATH,
                    MOCK_MODEL_NAME,
                    MOCK_ALGORITHM_NAME,
                    Map.of());
            projectCreator.createRulesProject();
            return Path.of(OPENAPI_OUT, projectName);
        } finally {
            Optional.ofNullable(projectCreator).ifPresent(OpenAPIProjectCreator::destroy);
        }
    }

    private static void assertDefaultProjectLayout(Path projectFolderPath, String sourceFile) {
        var descriptor = ProjectDescriptor.read(projectFolderPath);
        assertNotNull(descriptor);
        assertNull(descriptor.getName());
        assertNull(descriptor.getOpenapi());
        assertTrue(descriptor.getModules().isEmpty());
        assertTrue(Files.isRegularFile(projectFolderPath.resolve(MOCK_MODEL_PATH)));
        assertTrue(Files.isRegularFile(projectFolderPath.resolve(MOCK_ALGORITHM_PATH)));
        assertOpenAPIFile(projectFolderPath, sourceFile.toLowerCase(Locale.ROOT).endsWith(".json")
                ? "openapi.json"
                : "openapi.yaml");
    }

    private static void assertOpenAPIFile(Path projectFolderPath, String expectedPath) {
        assertTrue(Files.isRegularFile(projectFolderPath.resolve(expectedPath)));
    }

    private void ok(long startTime, String sourceFile) {
        final var ms = (System.nanoTime() - startTime) / 1000000;
        log.info("\u001B[1;32mSUCCESS\u001B[0m - in [\u001B[2;36m{}\u001B[0m] ({} ms)", sourceFile, ms);
    }

    private void error(int count, long startTime, String sourceFile, String msg, Object... args) {
        if (count == 0) {
            final var ms = (System.nanoTime() - startTime) / 1000000;
            log.error("\u001B[1;31mFAILURE\u001B[0m - in [\u001B[2;36m{}\u001B[0m] ({} ms)", sourceFile, ms);
        }
        log.error(msg, args);
    }

}
