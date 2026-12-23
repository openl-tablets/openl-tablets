package org.openl.studio.repositories.validator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.workspace.dtr.BranchedProject;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.RepositoryProjects;
import org.openl.rules.workspace.dtr.impl.MappedRepository;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.validation.AbstractConstraintValidatorTest;
import org.openl.studio.repositories.model.CreateUpdateProjectModel;

@SpringJUnitConfig(classes = MockConfiguration.class)
@TestPropertySource(properties = {"repository.design-pattern.new-branch.regex = release/.+",
        "repository.design-pattern.new-branch.regex-error = Use release/<name>",
        "repository.design-rating2.comment-template.comment-validation-pattern = \\\\p{Upper}{3,}-\\\\d+:?\\\\s+[^\\\\s].{4,}",
        "repository.design-rating2.comment-template.invalid-comment-message = Invalid comment"})
class CreateUpdateProjectModelValidatorTest extends AbstractConstraintValidatorTest {

    private static final Consumer<FeaturesBuilder> NO_EXTRA_FEATURES = builder -> {
    };

    @Autowired
    private CreateUpdateProjectModelValidator validator;

    @Autowired
    private DesignTimeRepository designTimeRepository;

    @BeforeEach
    void noProjects() {
        when(designTimeRepository.getProjectsInAllBranches(anyString())).thenReturn(RepositoryProjects.UNKNOWN);
    }

    @AfterEach
    void reset_mocks() {
        reset(designTimeRepository);
    }

    @Test
    void testCreateProject_Valid() throws IOException {
        mockDesignRepository(Repository.class, "design-rating", builder -> builder.setVersions(true));
        var model = bankRating(null);

        assertNull(validateAndGetResult(model, validator));
    }

    @Test
    void testCreateProject_Valid2() throws IOException {
        mockDesignRepository(Repository.class, "design-rating2", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design-rating2",
                "John Doe",
                "Example 1 - Bank Rating",
                null,
                "EPBDS-10682: Project 'Example 1 - Bank Rating' is created",
                false);

        assertNull(validateAndGetResult(model, validator));
    }

    @Test
    void testCreateProject_Valid3() throws IOException {
        mockDesignRepository(MappedRepository.class, "design-rating2", NO_EXTRA_FEATURES);
        var model = new CreateUpdateProjectModel("design-rating2",
                "John Doe",
                "Example 1 - Bank Rating",
                "foo/bar/Example 1 - Bank Rating",
                "EPBDS-10682: Project 'Example 1 - Bank Rating' is created",
                false);

        RulesProject mockProject = mock(RulesProject.class);
        when(mockProject.getRealPath()).thenReturn("foo/bar/foo");
        List res = new ArrayList<AProject>();
        res.add(mockProject);
        when(designTimeRepository.getProjectsInAllBranches(model.getRepoName()))
                .thenReturn(new RepositoryProjects(res, true));

        assertNull(validateAndGetResult(model, validator));
    }

    @Test
    void configuredBranchIsValidBeforeTheRepositoryHasItsFirstCommit() throws IOException {
        var repository = mockDesignRepository(BranchRepository.class,
                "design-rating",
                builder -> builder.setBranches(true));
        when(repository.getBaseBranch()).thenReturn("master");
        var model = onBranch("design-rating", "master");

        assertNull(validateAndGetResult(model, validator));

        verify(repository, never()).branchExists("master");
        verify(repository, never()).forBranch("master");
    }

    @Test
    void invalidBranchNameIsReportedAsAFieldError() throws IOException {
        var repository = mockDesignRepository(BranchRepository.class,
                "design-rating",
                builder -> builder.setBranches(true));
        when(repository.getBaseBranch()).thenReturn("master");
        var model = onBranch("design-rating", "feature bad");

        var result = validateAndGetResult(model, validator);

        assertEquals(1, result.getFieldErrorCount());
        assertEquals(0, result.getGlobalErrorCount());
        assertFieldError("branch",
                "Branch name contains reserved words or symbols.",
                model.getBranch(),
                result.getFieldError("branch"));
        verify(repository, never()).branchExists("feature bad");
        verify(repository, never()).forBranch("feature bad");
    }

    @Test
    void repositoryBranchPatternIsReportedAsAFieldError() throws IOException {
        var repository = mockDesignRepository(BranchRepository.class,
                "design-pattern",
                builder -> builder.setBranches(true));
        when(repository.getId()).thenReturn("design-pattern");
        when(repository.getBaseBranch()).thenReturn("master");
        when(repository.isValidBranchName("feature/rates")).thenReturn(true);
        when(repository.branchExists("feature/rates")).thenReturn(false);
        var model = onBranch("design-pattern", "feature/rates");

        var result = validateAndGetResult(model, validator);

        assertEquals(1, result.getFieldErrorCount());
        assertEquals(0, result.getGlobalErrorCount());
        assertFieldError("branch", "Use release/<name>", model.getBranch(), result.getFieldError("branch"));
        verify(repository, never()).forBranch("feature/rates");
    }

    @Test
    void existingBranchUsesItsRepositoryView() throws IOException {
        var repository = mockDesignRepository(BranchRepository.class,
                "design-rating",
                builder -> builder.setBranches(true));
        var target = mock(BranchRepository.class);
        when(target.supports()).thenReturn(new FeaturesBuilder(target).setBranches(true).build());
        when(repository.getBaseBranch()).thenReturn("master");
        when(repository.isValidBranchName("feature/rates")).thenReturn(true);
        when(repository.branchExists("feature/rates")).thenReturn(true);
        when(repository.forBranch("feature/rates")).thenReturn(target);
        var model = onBranch("design-rating", "feature/rates");

        assertNull(validateAndGetResult(model, validator));

        verify(repository).forBranch("feature/rates");
    }

    @Test
    void existingBranchUsesItsCanonicalName() throws IOException {
        var repository = mockDesignRepository(BranchRepository.class,
                "design-rating",
                builder -> builder.setBranches(true));
        var target = mock(BranchRepository.class);
        when(target.supports()).thenReturn(new FeaturesBuilder(target).setBranches(true).build());
        when(repository.getBaseBranch()).thenReturn("master");
        when(repository.isValidBranchName("FEATURE/RATES")).thenReturn(true);
        when(repository.branchExists("FEATURE/RATES")).thenReturn(true);
        when(repository.listBranches()).thenReturn(List.of("feature/rates"));
        when(repository.forBranch("feature/rates")).thenReturn(target);
        var model = onBranch("design-rating", "FEATURE/RATES");

        assertNull(validateAndGetResult(model, validator));

        verify(repository).forBranch("feature/rates");
        verify(repository, never()).forBranch("FEATURE/RATES");
    }

    @Test
    void validAbsentBranchUsesBaseViewForValidation() throws IOException {
        var repository = mockDesignRepository(BranchRepository.class,
                "design-rating",
                builder -> builder.setBranches(true));
        when(repository.getId()).thenReturn("design-rating");
        when(repository.getBaseBranch()).thenReturn("master");
        when(repository.isValidBranchName("feature/rates")).thenReturn(true);
        when(repository.branchExists("feature/rates")).thenReturn(false);
        when(repository.listBranches()).thenReturn(List.of());
        var model = onBranch("design-rating", "feature/rates");

        assertNull(validateAndGetResult(model, validator));

        verify(repository, never()).forBranch("feature/rates");
    }

    @Test
    void overwriteRejectsAProjectThatIsAbsentFromTheTargetBranch() throws Exception {
        var repository = mockDesignRepository(BranchRepository.class,
                "design-rating",
                builder -> builder.setBranches(true));
        var target = mock(BranchRepository.class);
        when(target.supports()).thenReturn(new FeaturesBuilder(target).setBranches(true).build());
        when(repository.getBaseBranch()).thenReturn("master");
        when(repository.isValidBranchName("feature/rates")).thenReturn(true);
        when(repository.branchExists("feature/rates")).thenReturn(true);
        when(repository.forBranch("feature/rates")).thenReturn(target);
        when(target.getBranch()).thenReturn("feature/rates");
        when(designTimeRepository.hasProject("design-rating", "Rates")).thenReturn(true);
        when(designTimeRepository.hasProjectInAnyBranch("design-rating", "Rates")).thenReturn(true);
        var model = new CreateUpdateProjectModel("design-rating",
                "John Doe",
                "Rates",
                null,
                null,
                true,
                "feature/rates");

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));

        assertEquals("Cannot create a project because the project with such name already exists.",
                getLocalMessage(exception));
        verify(designTimeRepository, never()).getProject("design-rating", "Rates");
    }

    @Test
    void overwriteWithoutAnExplicitBranchStillChecksTheConfiguredBranch() throws Exception {
        var repository = mockDesignRepository(BranchRepository.class,
                "design-rating",
                builder -> builder.setBranches(true));
        when(repository.getBranch()).thenReturn("master");
        when(designTimeRepository.hasProject("design-rating", "Rates")).thenReturn(true);
        when(designTimeRepository.hasProjectInAnyBranch("design-rating", "Rates")).thenReturn(true);
        var model = new CreateUpdateProjectModel("design-rating",
                "John Doe",
                "Rates",
                null,
                null,
                true);

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));

        assertEquals("Cannot create a project because the project with such name already exists.",
                getLocalMessage(exception));
        verify(designTimeRepository, never()).getProject("design-rating", "Rates");
    }

    @Test
    void overwriteValidatesTheMappedPathFromTheTargetBranch() throws Exception {
        var repository = mockDesignRepository(MappedRepository.class,
                "design-rating",
                builder -> builder.setBranches(true));
        var target = mock(MappedRepository.class);
        when(target.getDelegate()).thenReturn(target);
        when(target.supports()).thenReturn(new FeaturesBuilder(target)
                .setBranches(true)
                .setMappedFolders(true)
                .build());
        when(repository.getBaseBranch()).thenReturn("master");
        when(repository.isValidBranchName("feature/rates")).thenReturn(true);
        when(repository.branchExists("feature/rates")).thenReturn(true);
        when(repository.forBranch("feature/rates")).thenReturn(target);
        when(target.getBranch()).thenReturn("feature/rates");
        var model = new CreateUpdateProjectModel("design-rating",
                "John Doe",
                "Rates",
                "feature/Rates",
                null,
                true,
                "feature/rates");
        var branchProject = mock(AProject.class);
        when(branchProject.getRealPath()).thenReturn(model.getFullPath());
        var branchedProject = mock(BranchedProject.class);
        when(branchedProject.entry("feature/rates"))
                .thenReturn(Optional.of(
                        new BranchedProject.BranchEntry(branchProject, mock(BranchStatus.class), null)));
        when(designTimeRepository.getBranchedProject("design-rating", "Rates"))
                .thenReturn(Optional.of(branchedProject));

        assertNull(validateAndGetResult(model, validator));

        verify(designTimeRepository, never()).getProject("design-rating", "Rates");
    }

    @Test
    void testCreateProject_NotValid() throws IOException {
        mockDesignRepository(Repository.class, "design-rating", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel(null, null, null, null, null, false);

        var bindingResult = validateAndGetResult(model, validator);
        assertEquals(3, bindingResult.getFieldErrorCount());
        assertEquals(0, bindingResult.getGlobalErrorCount());
        assertFieldError("repoName", "Cannot be empty.", null, bindingResult.getFieldError("repoName"));
        assertFieldError("author", "Cannot be empty.", null, bindingResult.getFieldError("author"));
        assertFieldError("projectName",
                "The project name cannot be empty.",
                null,
                bindingResult.getFieldError("projectName"));
    }

    @Test
    void testCreateProject_NotValid2() throws IOException {
        mockDesignRepository(Repository.class, "design-rating", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design-rating",
                "John Doe",
                "Foo?",
                "/foo",
                null,
                false);

        var bindingResult = validateAndGetResult(model, validator);
        assertEquals(2, bindingResult.getFieldErrorCount());
        assertEquals(0, bindingResult.getGlobalErrorCount());
        assertFieldError("path",
                "The path in the repository cannot start with '/'.",
                model.getPath(),
                bindingResult.getFieldError("path"));
        assertFieldError("projectName",
                "The specified name is not a valid project name. Name cannot contain forbidden characters (\\, /, :, ;, <, >, ?, *, %, ', [, ], |, \"), start with space, end with space or dot.",
                model.getProjectName(),
                bindingResult.getFieldError("projectName"));
    }

    @Test
    void testCreateProject_NotValid3() throws IOException {
        mockDesignRepository(Repository.class, "design-rating", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design-rating",
                "John Doe",
                "COM6",
                "foo/COM6/bar",
                null,
                false);

        var bindingResult = validateAndGetResult(model, validator);
        assertEquals(2, bindingResult.getFieldErrorCount());
        assertEquals(0, bindingResult.getGlobalErrorCount());
        assertFieldError("path", "'COM6' is a reserved word.", model.getPath(), bindingResult.getFieldError("path"));
        assertFieldError("projectName",
                "The specified project name is a reserved word.",
                model.getProjectName(),
                bindingResult.getFieldError("projectName"));
    }

    @Test
    void testCreateProject_NotValid4() throws IOException {
        mockDesignRepository(Repository.class, "design-rating", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design-rating",
                "John Doe",
                "Hello World",
                "foo/?/bar/Hello World",
                null,
                false);

        var bindingResult = validateAndGetResult(model, validator);
        assertEquals(1, bindingResult.getFieldErrorCount());
        assertEquals(0, bindingResult.getGlobalErrorCount());
        assertFieldError("path",
                "Name cannot contain forbidden characters (\\, /, :, ;, <, >, ?, *, %, ', [, ], |, \"), start with space, end with space or dot.",
                model.getPath(),
                bindingResult.getFieldError("path"));
    }

    @Test
    void testCreateProject_NotValid5() throws IOException {
        mockDesignRepository(Repository.class, "design-rating", builder -> builder.setVersions(true));
        var model = bankRating("foo/bar/Example 1 - Bank Rating");
        when(designTimeRepository.hasProjectInAnyBranch("design-rating", model.getProjectName()))
                .thenReturn(Boolean.TRUE);

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));
        assertEquals("Cannot create a project because the project with such name already exists.",
                getLocalMessage(exception));
    }

    @Test
    void testCreateProject_NotValid6() throws IOException {
        var mockedRepo = mockDesignRepository(MappedRepository.class, "design-rating", NO_EXTRA_FEATURES);
        var model = bankRating("foo/bar/Example 1 - Bank Rating");

        var fileData = mock(FileData.class);
        when(mockedRepo.check(model.getFullPath())).thenReturn(fileData);

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));
        assertEquals(
                "Cannot create a project because the project with such path already exists. Try importing that project from the repository or use another path or name for a new project.",
                getLocalMessage(exception));
    }

    @Test
    void testCreateProject_DeletedMappedPathIsAvailable() throws IOException {
        var mockedRepo = mockDesignRepository(MappedRepository.class, "design-rating", NO_EXTRA_FEATURES);
        var model = bankRating("foo/bar/Example 1 - Bank Rating");
        var deletedProject = new FileData();
        deletedProject.setDeleted(true);

        when(mockedRepo.check(model.getFullPath())).thenReturn(deletedProject);

        assertNull(validateAndGetResult(model, validator));
    }

    /** The repository holds a new project of another instance, but the list of the projects does not. */
    @Test
    void aProjectTheListDoesNotHoldYetIsNotOverwritten() throws IOException {
        var mockedRepo = mockDesignRepository(Repository.class, "design-rating", NO_EXTRA_FEATURES);
        when(designTimeRepository.getRulesLocation()).thenReturn("DESIGN/rules/");
        var written = mock(FileData.class);
        when(mockedRepo.check("DESIGN/rules/Example 1 - Bank Rating")).thenReturn(written);
        var model = bankRating(null);

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));
        assertEquals("openl.error.409.duplicated.project.message", exception.getErrorCode());
    }

    /** The parent folder of a new project can exist and hold other projects. */
    @Test
    void aProjectIsCreatedInAFolderThatExists() throws IOException {
        var mockedRepo = mockDesignRepository(MappedRepository.class, "design-rating", NO_EXTRA_FEATURES);
        var folder = mock(FileData.class);
        when(mockedRepo.check("foo/bar")).thenReturn(folder);
        var neighbour = projectAt("foo/bar/Neighbour");
        when(designTimeRepository.getProjectsInAllBranches("design-rating")).thenReturn(neighbour);

        assertNull(validateAndGetResult(bankRatingInFolder("foo/bar"), validator));
    }

    @Test
    void aProjectIsNotCreatedOverAFolderOfItsName() throws IOException {
        var mockedRepo = mockDesignRepository(MappedRepository.class, "design-rating", NO_EXTRA_FEATURES);
        var taken = mock(FileData.class);
        when(mockedRepo.check("foo/bar/Example 1 - Bank Rating")).thenReturn(taken);
        var model = bankRatingInFolder("foo/bar");

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));
        assertEquals("openl.error.409.duplicated.project.1.message", exception.getErrorCode());
    }

    /** The list of the projects that the user can see does not have the other project. */
    @Test
    void aProjectIsNotCreatedInTheFolderOfAnotherProject() throws IOException {
        mockDesignRepository(MappedRepository.class, "design-rating", NO_EXTRA_FEATURES);
        var other = projectAt("foo/bar");
        when(designTimeRepository.getProjectsInAllBranches("design-rating")).thenReturn(other);
        when(designTimeRepository.getProjects("design-rating")).thenReturn(List.of());
        var model = bankRatingInFolder("foo/bar");

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));
        assertEquals("openl.error.409.duplicated.project.2.message", exception.getErrorCode());
    }

    @Test
    void testCreateProject_NotValid7() throws IOException {
        mockDesignRepository(MappedRepository.class, "design-rating", NO_EXTRA_FEATURES);
        var model = bankRating("foo/bar/Example 1 - Bank Rating");

        RulesProject mockProject = mock(RulesProject.class);
        when(mockProject.getRealPath()).thenReturn("foo");
        List res = new ArrayList<AProject>();
        res.add(mockProject);
        when(designTimeRepository.getProjectsInAllBranches(model.getRepoName()))
                .thenReturn(new RepositoryProjects(res, true));

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));
        assertEquals("Cannot create a project because the path conflicts with the existing project.",
                getLocalMessage(exception));
    }

    @Test
    void testCreateProject_NotValid8() throws IOException {
        mockDesignRepository(MappedRepository.class, "design-rating", NO_EXTRA_FEATURES);
        var model = bankRating("foo/bar/Example 1 - Bank Rating");

        RulesProject mockProject = mock(RulesProject.class);
        when(mockProject.getRealPath()).thenReturn("foo/bar/Example 1 - Bank Rating/foo");
        List res = new ArrayList<AProject>();
        res.add(mockProject);
        when(designTimeRepository.getProjectsInAllBranches(model.getRepoName()))
                .thenReturn(new RepositoryProjects(res, true));

        var exception = assertThrows(ConflictException.class, () -> validateAndGetResult(model, validator));
        assertEquals("Cannot create a project because the path conflicts with the existing project.",
                getLocalMessage(exception));
    }

    @Test
    void testCreateProject_NotValid9() throws IOException {
        mockDesignRepository(Repository.class, "design-rating2", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design-rating2",
                "John Doe",
                "Example 1 - Bank Rating",
                "foo/Example 1 - Bank Rating",
                "Project is created",
                false);

        var bindingResult = validateAndGetResult(model, validator);
        assertEquals(2, bindingResult.getFieldErrorCount());
        assertEquals(0, bindingResult.getGlobalErrorCount());

        assertFieldError("path",
                "Design repository does not support folders. The path must be empty.",
                model.getPath(),
                bindingResult.getFieldError("path"));

        assertFieldError("comment",
                "The comment is not valid: Invalid comment.",
                model.getComment(),
                bindingResult.getFieldError("comment"));
    }

    @Test
    void testCreateProject_NotValid10() throws IOException {
        mockDesignRepository(Repository.class, "design-rating", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design-rating",
                "John Doe",
                "Foo",
                "foo//bar",
                null,
                false);

        var bindingResult = validateAndGetResult(model, validator);
        assertEquals(1, bindingResult.getFieldErrorCount());
        assertEquals(0, bindingResult.getGlobalErrorCount());
        assertFieldError("path",
                "Name cannot contain forbidden characters (\\, /, :, ;, <, >, ?, *, %, ', [, ], |, \"), start with space, end with space or dot.",
                model.getPath(),
                bindingResult.getFieldError("path"));
    }

    @Test
    void testCreateProject_NotValid11() throws IOException {
        mockDesignRepository(Repository.class, "design-rating", builder -> builder.setVersions(true));
        var model = new CreateUpdateProjectModel("design-rating",
                "John Doe",
                "Foo",
                "/foo/",
                null,
                false);

        var bindingResult = validateAndGetResult(model, validator);
        assertEquals(2, bindingResult.getFieldErrorCount());
        assertEquals(0, bindingResult.getGlobalErrorCount());
        assertTrue(bindingResult.getFieldErrors("path").stream().anyMatch(error -> "The path in the repository cannot end with '/'.".equals(error.getDefaultMessage())));
        assertTrue(bindingResult.getFieldErrors("path").stream().anyMatch(error -> "The path in the repository cannot start with '/'.".equals(error.getDefaultMessage())));
    }

    @Test
    void testUpdateProject() throws IOException, ProjectException {
        var repository = mockDesignRepository(MappedRepository.class, "design-rating2", NO_EXTRA_FEATURES);
        var model = new CreateUpdateProjectModel("design-rating2",
                "John Doe",
                "Example 1 - Bank Rating",
                "foo/bar/Example 1 - Bank Rating",
                "EPBDS-10682: Project 'Example 1 - Bank Rating' is created",
                true);
        RulesProject mockProject = mock(RulesProject.class);
        when(mockProject.getRealPath()).thenReturn("foo/bar/Example 1 - Bank Rating");
        var branchedProject = mock(BranchedProject.class);
        when(branchedProject.entry("main"))
                .thenReturn(Optional.of(
                        new BranchedProject.BranchEntry(mockProject, mock(BranchStatus.class), null)));

        when(repository.getBranch()).thenReturn("main");
        when(designTimeRepository.hasProject("design-rating2", model.getProjectName())).thenReturn(Boolean.TRUE);
        when(designTimeRepository.getProject("design-rating2", model.getProjectName())).thenReturn(mockProject);
        when(designTimeRepository.getBranchedProject("design-rating2", model.getProjectName()))
                .thenReturn(Optional.of(branchedProject));

        assertNull(validateAndGetResult(model, validator));

        when(mockProject.getRealPath()).thenReturn("foo/bar/foo");
        var exception = assertThrows(NotFoundException.class, () -> validateAndGetResult(model, validator));
        assertEquals("The project 'Example 1 - Bank Rating' is not found.", getLocalMessage(exception));

        when(mockProject.getRealPath()).thenAnswer(inwok -> {
            throw new ProjectException("Project 'Example 1 - Bank Rating' is not found.");
        });
        exception = assertThrows(NotFoundException.class, () -> validateAndGetResult(model, validator));
        assertEquals("The project 'Example 1 - Bank Rating' is not found.", getLocalMessage(exception));
    }

    private <T extends Repository> T mockDesignRepository(Class<T> tClass,
                                                          String repoName,
                                                          Consumer<FeaturesBuilder> featureConfig) throws IOException {
        T mockedRepo = mock(tClass);
        when(designTimeRepository.getRepository(repoName)).thenReturn(mockedRepo);

        when(mockedRepo.check(anyString())).thenReturn(null);

        var featuresBuilder = new FeaturesBuilder(mockedRepo);
        if (MappedRepository.class.isAssignableFrom(tClass)) {
            when(((MappedRepository) mockedRepo).getDelegate()).thenReturn(mockedRepo);
            featuresBuilder.setMappedFolders(true);
        }
        featureConfig.accept(featuresBuilder);
        when(mockedRepo.supports()).thenReturn(featuresBuilder.build());

        return mockedRepo;
    }

    private static CreateUpdateProjectModel bankRating(@Nullable String path) {
        return new CreateUpdateProjectModel("design-rating", "John Doe", "Example 1 - Bank Rating", path, null, false);
    }

    private static CreateUpdateProjectModel bankRatingInFolder(String folder) {
        return CreateUpdateProjectModel.inFolder("design-rating", "John Doe", "Example 1 - Bank Rating", folder, null,
                null);
    }

    private static RepositoryProjects projectAt(String folder) {
        var project = mock(RulesProject.class);
        when(project.getRealPath()).thenReturn(folder);
        return new RepositoryProjects(List.of(project), true);
    }

    private static CreateUpdateProjectModel onBranch(String repository, String branch) {
        return new CreateUpdateProjectModel(repository, "John Doe", "Example 1 - Bank Rating", null, null, false, branch);
    }
}
