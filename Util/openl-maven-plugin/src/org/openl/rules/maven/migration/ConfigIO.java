package org.openl.rules.maven.migration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import lombok.extern.slf4j.Slf4j;

import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.model.RulesDeploy;

/**
 * Shared read-transform-write helper used by every {@code rules.xml} and {@code rules-deploy.xml} migrator
 * ({@link ConfigEmptyTagMigrator} for empty-tag cleanup, plus the {@code config.project.*} and
 * {@code config.deploy.*} content-specific migrators such as {@link ConfigProjectCwProcessorMigrator} and
 * {@link ConfigDeployRuntimeContextMigrator}).
 *
 * @author Yury Molchan
 */
@Slf4j
final class ConfigIO {

    private ConfigIO() {
    }

    /**
     * Reads {@code rules.xml}, lets {@code transform} mutate the deserialized model, and writes the file
     * back only when the JAXB-serialized result differs from the original on disk. A {@code Migrate: …}
     * info line is emitted only in that "actually changed" case — silent migrators leave no trace.
     *
     * @return single-element list with the rewritten path when content changed, empty list otherwise
     * (missing file or no-op transformation).
     */
    static List<Path> project(Migrator migrator, Path sourceFolder, Consumer<ProjectDescriptor> transform)
            throws IOException {
        return roundtrip(migrator,
                sourceFolder.resolve(ProjectDescriptor.FILE_NAME),
                ProjectDescriptor.read(sourceFolder),
                transform,
                ProjectDescriptor::toBytes);
    }

    /**
     * Does the same as {@link #project} for {@code rules-deploy.xml}.
     */
    static List<Path> deploy(Migrator migrator, Path sourceFolder, Consumer<RulesDeploy> transform)
            throws IOException {
        return roundtrip(migrator,
                sourceFolder.resolve(RulesDeploy.FILE_NAME),
                RulesDeploy.read(sourceFolder),
                transform,
                RulesDeploy::toBytes);
    }

    private static <T> List<Path> roundtrip(Migrator migrator,
                                            Path file,
                                            T model,
                                            Consumer<T> transform,
                                            Function<T, byte[]> toBytes) throws IOException {
        if (model == null) {
            return List.of();
        }
        transform.accept(model);
        var marshaled = toBytes.apply(model);
        if (Arrays.equals(Files.readAllBytes(file), marshaled)) {
            return List.of();
        }
        log.info("Migrate: {} ({})", file.getFileName(), migrator.getCommitMessage());
        Files.write(file, marshaled);
        return List.of(file);
    }
}
