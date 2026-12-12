package org.openl.studio.projects.validator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.studio.common.validation.AbstractConstraintValidatorTest;

/**
 * @author Vladyslav Pikus
 */
@SpringJUnitConfig(classes = MockConfiguration.class)
class NewBranchValidatorTest extends AbstractConstraintValidatorTest {

    private NewBranchValidator validator;
    private BranchRepository branchRepository;

    @BeforeEach
    void setUp() throws IOException {
        branchRepository = mock(BranchRepository.class);
        when(branchRepository.isValidBranchName(any())).thenReturn(true);
        when(branchRepository.listBranches()).thenReturn(List.of());
        validator = new NewBranchValidator(branchRepository, null, null);
    }

    @Test
    void test_validate_basic() {
        var result = validateAndGetResult(" ", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("The branch name cannot be empty.", result.getGlobalError());

        result = validateAndGetResult("branch\\name", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError(
                "Invalid branch name. Must not contain whitespaces or following characters: \\ : * ? \" < > | { } ~ ^",
                result.getGlobalError());

        result = validateAndGetResult("./branch-name", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("Invalid branch name. Cannot start with '.' or '/'.", result.getGlobalError());

        result = validateAndGetResult("foo/./branch-name", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("Invalid branch name. Should not contain consecutive symbols '.' or '/'.",
                result.getGlobalError());

        result = validateAndGetResult(".lock", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("Invalid branch name. Should not contain '.lock/' or end with '.lock'.",
                result.getGlobalError());

        result = validateAndGetResult(".lock/foo", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("Invalid branch name. Should not contain '.lock/' or end with '.lock'.",
                result.getGlobalError());
    }

    @Test
    void test_validate_repository() {
        var branchName = "invalid_branch_name";
        when(branchRepository.isValidBranchName(branchName)).thenReturn(false);

        var result = validateAndGetResult(branchName, validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("Branch name contains reserved words or symbols.", result.getGlobalError());
    }

    @Test
    void test_validate_repository_1() throws IOException {
        when(branchRepository.listBranches()).thenReturn(List.of("FoO"));

        var result = validateAndGetResult("foo", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("Branch 'foo' already exists in repository.", result.getGlobalError());
    }

    @Test
    void test_validate_repository_2() throws IOException {
        when(branchRepository.listBranches()).thenReturn(List.of("foo"));

        var result = validateAndGetResult("foo/bar", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("""
                Cannot create the branch 'foo/bar' because the branch 'foo' already exists.
                Explanation: for example a branch 'foo/bar' exists. That branch can be considered as a file bar located in the folder 'foo'.
                So you cannot create a branch 'foo/bar/baz' because you cannot create the folder 'foo/bar': the file with such name already exists.""", result.getGlobalError());
    }

    @Test
    void aBranchIsRefusedWhereAnotherOneKeepsAFolderOfItsName() throws IOException {
        when(branchRepository.listBranches()).thenReturn(List.of("main", "foo/bar"));

        var result = validateAndGetResult("foo", validator);
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("""
                Cannot create the branch 'foo' because the branch 'foo/bar' already exists.
                Explanation: a branch 'foo/bar' can be considered as a file located in the folder 'foo'.
                So you cannot create a branch 'foo': the folder with such name already exists.""", result.getGlobalError());
        assertNull(validateAndGetResult("fo", validator));
    }

    @Test
    void aFolderClashIgnoresTheLetterCaseAsTheBranchNamesDo() throws IOException {
        when(branchRepository.listBranches()).thenReturn(List.of("Foo"));
        var result = validateAndGetResult("foo/bar", validator);
        assertEquals(1, result.getGlobalErrorCount());
        assertEquals("branch.name.exists.1.message", result.getGlobalError().getCode());

        when(branchRepository.listBranches()).thenReturn(List.of("Foo/Bar"));
        result = validateAndGetResult("foo", validator);
        assertEquals(1, result.getGlobalErrorCount());
        assertEquals("branch.name.exists.2.message", result.getGlobalError().getCode());
    }

    @Test
    void test_validate() {
        assertNull(validateAndGetResult("foo", validator));
        assertNull(validateAndGetResult("foo/bar", validator));
        assertNull(validateAndGetResult("a", validator));
        assertNull(validateAndGetResult("a/b", validator));
    }

    @Test
    void test_validate_single_dot_or_slash() {
        assertObjectError("Invalid branch name. Cannot start with '.' or '/'.",
                validateAndGetResult(".", validator).getGlobalError());
        assertObjectError("Invalid branch name. Cannot start with '.' or '/'.",
                validateAndGetResult("/", validator).getGlobalError());
    }

    @Test
    void test_validate_customRegex() {
        validator = new NewBranchValidator(branchRepository,
                "^[a-z0-9_\\-]+$",
                "Only lowercase letters, numbers, underscores and dashes are allowed.");
        assertNull(validateAndGetResult("foo", validator));

        var result = validateAndGetResult("FOOOO", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("Only lowercase letters, numbers, underscores and dashes are allowed.",
                result.getGlobalError());
    }

    @Test
    void test_validate_customRegex_noCustomMessage() {
        validator = new NewBranchValidator(branchRepository, "^[a-z0-9_\\-]+$", null);

        var result = validateAndGetResult("FOOOO", validator);
        assertEquals(0, result.getFieldErrorCount());
        assertEquals(1, result.getGlobalErrorCount());
        assertObjectError("Branch name must match the following pattern: ^[a-z0-9_\\-]+$.", result.getGlobalError());
    }

}
