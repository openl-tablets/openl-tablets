package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import org.openl.OpenClassUtil;

/**
 * The class loader the {@code test} goal reads the classes of the tests with.
 *
 * @author Yury Molchan
 */
class TestMojoTest {

    @Test
    void aModuleByModuleRunThatFailsLeavesNoFileOfTheClasspathOpen(@TempDir Path folder) throws Exception {
        var project = Files.createDirectory(folder.resolve("project"));
        Files.createFile(project.resolve("Rules.xlsx"));
        var classes = Files.createDirectory(folder.resolve("classes"));
        Files.writeString(classes.resolve("probe.txt"), "probe");
        var mojo = mojo(folder, classes);
        var loader = ArgumentCaptor.forClass(ClassLoader.class);
        var sourcePath = project.toString();

        try (var released = mockStatic(OpenClassUtil.class, CALLS_REAL_METHODS)) {
            // A project with dependencies and no workspace folder fails before any of its modules is read
            assertThrows(NullPointerException.class, () -> mojo.execute(sourcePath, true));

            released.verify(() -> OpenClassUtil.releaseClassLoader(loader.capture()));
        }
        // A closed class loader finds nothing
        assertNull(loader.getValue().getResource("probe.txt"));
    }

    private static TestMojo mojo(Path folder, Path classes) throws ReflectiveOperationException, IOException {
        var mojo = new TestMojo();
        setField(mojo, "testSourceDirectory", folder.resolve("openl").toFile());
        setField(mojo, "singleModuleMode", true);
        setField(mojo, "classpath", List.of(classes.toRealPath().toString()));
        return mojo;
    }

    private static void setField(Object target, String name, Object value) throws ReflectiveOperationException {
        var field = TestMojo.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
