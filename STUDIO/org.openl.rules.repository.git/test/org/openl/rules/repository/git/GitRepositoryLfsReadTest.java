package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lfs.LfsPointer;
import org.eclipse.jgit.lfs.lib.LongObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import org.openl.util.HashingUtils;

/** A file kept in Git LFS is downloaded by the first read of it. */
@Timeout(20)
class GitRepositoryLfsReadTest {

    private static final String WORKBOOK = "rules.xlsx";
    private static final String SMALL_WORKBOOK = "small.xlsx";
    private static final String TEXT = "rules.xml";

    private final byte[] content = new byte[100_000];
    private final byte[] smallContent = "small".getBytes(StandardCharsets.UTF_8);
    private final AtomicInteger downloads = new AtomicInteger();
    private final CountDownLatch halfSent = new CountDownLatch(1);
    private final CountDownLatch sendTheRest = new CountDownLatch(1);

    @TempDir
    private File root;
    private HttpServer server;
    @AutoClose
    private Git other;
    @AutoClose
    private GitRepository repo;

    @BeforeEach
    void setUp() throws Exception {
        Arrays.fill(content, (byte) 'x');

        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        var url = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
        server.createContext("/objects/batch", exchange -> {
            var request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            var asked = request.contains(HashingUtils.sha256Hex(content)) ? content : smallContent;
            var answer = """
                    {"objects":[{"oid":"%s","size":%d,"actions":{"download":{"href":"%s/%s"}}}]}\
                    """.formatted(HashingUtils.sha256Hex(asked),
                    asked.length,
                    url,
                    asked == content ? "slow" : "small");
            send(exchange, answer.getBytes(StandardCharsets.UTF_8));
        });
        server.createContext("/slow", this::sendInTwoHalves);
        server.createContext("/small", exchange -> send(exchange, smallContent));
        server.start();

        var remoteFolder = new File(root, "remote");
        Git.init().setBare(true).setInitialBranch("master").setDirectory(remoteFolder).call().close();
        var otherFolder = new File(root, "other");
        other = Git.cloneRepository().setURI(remoteFolder.toURI().toString()).setDirectory(otherFolder).call();
        // This clone has no LFS, whatever the Git settings of the machine are: a pointer is committed as it is.
        TestGitUtils.createNewFile(new File(otherFolder, ".git/info"), "attributes", "*.xlsx -filter\n");
        TestGitUtils.createNewFile(otherFolder, ".gitattributes", "*.xlsx filter=lfs\n");
        TestGitUtils.createNewFile(otherFolder, TEXT, "<project/>");
        TestGitUtils.commitAndPush(other, "master");

        var localFolder = new File(root, "repositories/local");
        repo = TestGitUtils.openRepository("design", remoteFolder.toURI().toString(), localFolder,
                localFolder.getParent(), "master", true, true);
        try (var local = Git.open(localFolder)) {
            var config = local.getRepository().getConfig();
            config.setString("lfs", null, "url", url);
            config.save();
        }

        // Another user pushes the workbooks
        writePointer(WORKBOOK, content);
        writePointer(SMALL_WORKBOOK, smallContent);
        TestGitUtils.commitAndPush(other, "master");
        repo.getLastRevision();
    }

    private void writePointer(String name, byte[] data) throws IOException {
        var pointer = new ByteArrayOutputStream();
        new LfsPointer(LongObjectId.fromString(HashingUtils.sha256Hex(data)), data.length).encode(pointer);
        Files.write(new File(other.getRepository().getWorkTree(), name).toPath(), pointer.toByteArray());
    }

    @AfterEach
    void tearDown() {
        sendTheRest.countDown();
        server.stop(0);
    }

    @Test
    void readersOfAFileBeingDownloadedWaitForTheWholeOfIt() throws Exception {
        var first = CompletableFuture.supplyAsync(() -> read(WORKBOOK));
        assertTrue(halfSent.await(10, TimeUnit.SECONDS));
        var second = CompletableFuture.supplyAsync(() -> read(WORKBOOK));

        // The other files are read meanwhile, in LFS or not
        assertEquals("<project/>", new String(readInTime(TEXT), StandardCharsets.UTF_8));
        assertArrayEquals(smallContent, readInTime(SMALL_WORKBOOK));
        // The second read comes while half of the file is there
        CompletableFuture.anyOf(second).completeOnTimeout(null, 500, TimeUnit.MILLISECONDS).join();
        sendTheRest.countDown();

        assertArrayEquals(content, first.join());
        assertArrayEquals(content, second.join());
        assertEquals(1, downloads.get());
    }

    private byte[] readInTime(String path) throws Exception {
        return CompletableFuture.supplyAsync(() -> read(path)).get(10, TimeUnit.SECONDS);
    }

    private byte[] read(String path) {
        try (var stream = repo.read(path).getStream()) {
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void send(HttpExchange exchange, byte[] data) throws IOException {
        exchange.sendResponseHeaders(200, data.length);
        exchange.getResponseBody().write(data);
        exchange.close();
    }

    private void sendInTwoHalves(HttpExchange exchange) throws IOException {
        downloads.incrementAndGet();
        exchange.sendResponseHeaders(200, content.length);
        var body = exchange.getResponseBody();
        body.write(content, 0, content.length / 2);
        body.flush();
        halfSent.countDown();
        try {
            sendTheRest.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        body.write(content, content.length / 2, content.length - content.length / 2);
        exchange.close();
    }
}
