package org.openl.rules.lang.xls.load;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.lang.xls.TestWorkbooks;
import org.openl.source.impl.PathSourceCodeModule;

/**
 * A workbook is read from the file once, however many callers ask for it first at the same time.
 *
 * @author Yury Molchan
 */
class GreedyLazyWorkbookLoaderTest {

    @Test
    void concurrentCallersReadTheFileOnce(@TempDir Path folder) throws Exception {
        var file = TestWorkbooks.writeOneCell(folder);
        var reads = new AtomicInteger();
        // A reader waits for the other one to start reading too; it goes on alone when the other one does not come.
        var bothReading = new CyclicBarrier(2);
        var source = new PathSourceCodeModule(file) {
            @Override
            public InputStream getByteStream() {
                reads.incrementAndGet();
                try {
                    bothReading.await(1, TimeUnit.SECONDS);
                } catch (BrokenBarrierException | TimeoutException e) {
                    // the other caller waits for this one to read
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.getByteStream();
            }
        };
        var loader = new GreedyLazyWorkbookLoader(source);

        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = threads.submit(loader::getWorkbook);
            var second = threads.submit(loader::getWorkbook);

            assertSame(first.get(), second.get());
        }
        assertEquals(1, reads.get());
    }

    @Test
    void namesTheFileThatIsNotAWorkbook(@TempDir Path folder) throws Exception {
        var file = Files.writeString(folder.resolve("Broken Rules.xlsx"), "not a workbook");
        var loader = new GreedyLazyWorkbookLoader(new PathSourceCodeModule(file));

        var error = assertThrows(OpenlNotCheckedException.class, loader::getWorkbook);

        assertTrue(error.getMessage().startsWith("Cannot open source file 'Broken Rules.xlsx' or file is corrupted: "),
                error.getMessage());
    }
}
