package org.openl.studio.compare.service;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import org.openl.studio.compare.messaging.SocketComparisonProgressListenerFactory;
import org.openl.studio.compare.model.ComparisonStartedView;
import org.openl.studio.security.CurrentUserInfo;

/**
 * Starts comparisons, wherever the two files come from.
 *
 * <p>A comparison is named as it starts and runs on its own, so the caller answers with the name and
 * the result is read by it afterwards. The files a comparison reads belong to it: they are put down
 * when it is released, and taken back at once when it could not be started at all. A comparison started but not
 * registered runs to its end, and is then closed and its files deleted.
 */
@Component
@RequiredArgsConstructor
public class ComparisonLauncher {

    private final ExcelComparisonService comparisonService;
    private final ComparisonRegistry registry;
    private final ComparisonFileStore fileStore;
    private final SocketComparisonProgressListenerFactory listenerFactory;
    private final CurrentUserInfo currentUserInfo;

    /**
     * Starts comparing two uploaded files.
     *
     * @param first  the first uploaded file
     * @param second the second uploaded file
     * @return the name the comparison is read and watched by
     * @throws IOException when an upload cannot be written
     */
    public ComparisonStartedView start(MultipartFile first, MultipartFile second) throws IOException {
        return start(fileStore.store(first, second));
    }

    /**
     * Starts comparing two files that are already on disk.
     *
     * <p>The comparison reads copies of them, so whatever happens to the files afterwards - a version
     * restored, a project closed - leaves the comparison on screen alone.
     *
     * @param files the two files to compare
     * @return the name the comparison is read and watched by
     * @throws IOException when a file cannot be copied
     */
    public ComparisonStartedView startCopyOf(List<Path> files) throws IOException {
        return start(fileStore.copy(files));
    }

    /**
     * Starts comparing files that are read rather than kept on disk - a revision of a project, its working copy.
     *
     * <p>Two files are compared with each other. Three files are a base and two versions made from it: the base is
     * compared with both versions at once.
     *
     * @param files the content of the two files to compare, or of the base, your version and their version, in that
     *              order
     * @return the name the comparison is read and watched by
     * @throws IOException when the content cannot be written
     */
    public ComparisonStartedView startContentOf(List<ComparisonContent> files) throws IOException {
        return start(fileStore.store(files));
    }

    /**
     * Runs the comparison of the files the store has taken over: of two versions, or of the base and the two
     * versions of a conflict.
     */
    private ComparisonStartedView start(List<Path> files) {
        var comparisonId = UUID.randomUUID().toString();
        CompletableFuture<? extends Closeable> comparison;
        try {
            var listener = listenerFactory.create(currentUserInfo.getUserName(), comparisonId);
            comparison = files.size() == 3
                    ? comparisonService.compare(listener, files.getFirst(), files.get(1), files.get(2))
                    : comparisonService.compare(listener, files.getFirst(), files.get(1));
        } catch (RuntimeException e) {
            // Nothing was started, so nothing owns the files. A comparison that could not be started -
            // the executor is full, the Studio is stopping - takes them with it.
            fileStore.delete(files);
            throw e;
        }
        try {
            registry.register(comparisonId, files, comparison);
        } catch (RuntimeException e) {
            // The comparison is reading the files by now and cannot be stopped: nothing holds it, so the workbooks
            // it ends with are closed here, and its files deleted once it stops reading them.
            comparison.whenComplete((result, error) -> {
                if (result != null) {
                    ComparisonRegistry.close(result);
                }
                fileStore.delete(files);
            });
            throw e;
        }
        return new ComparisonStartedView(comparisonId);
    }
}
