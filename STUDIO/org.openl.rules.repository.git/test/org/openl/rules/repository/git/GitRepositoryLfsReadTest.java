package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand;
import org.eclipse.jgit.lfs.Lfs;
import org.eclipse.jgit.lfs.LfsPointer;
import org.eclipse.jgit.lfs.lib.LongObjectId;
import org.eclipse.jgit.util.LfsFactory;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.ConflictResolveData;
import org.openl.rules.repository.api.FileItem;
import org.openl.util.HashingUtils;
import org.openl.util.IOUtils;

/** An interrupted LFS download must not affect later reads, saves or merges. */
@NullMarked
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
    private Path cachedWorkbook;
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
            var workbook = request.contains(HashingUtils.sha256Hex(content));
            var asked = workbook ? content : smallContent;
            var answer = """
                    {"objects":[{"oid":"%s","size":%d,"actions":{"download":{"href":"%s/%s"}}}]}\
                    """.formatted(HashingUtils.sha256Hex(asked),
                    asked.length,
                    url,
                    workbook ? "slow" : "small");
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
            cachedWorkbook = new Lfs(local.getRepository())
                    .getMediaFile(LongObjectId.fromString(HashingUtils.sha256Hex(content)));
            var config = local.getRepository().getConfig();
            config.setString("lfs", null, "url", url);
            config.save();
        }
    }

    private void pushWorkbooks() throws Exception {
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
        pushWorkbooks();
        var first = CompletableFuture.supplyAsync(() -> read(WORKBOOK));
        assertTrue(halfSent.await(10, TimeUnit.SECONDS));
        assertFalse(Files.exists(cachedWorkbook));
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

    @Test
    void retriesAfterConnectionBreaks() throws Exception {
        assertRetry(this::interruptDownload);
    }

    private void interruptDownload(HttpExchange exchange) throws IOException {
        try (exchange) {
            halfSent.countDown();
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content, 0, content.length / 2);
        }
    }

    @Test
    void retriesAfterShortResponse() throws Exception {
        assertRetry(exchange -> send(exchange, Arrays.copyOf(content, content.length / 2)));
    }

    @Test
    void retriesAfterReceivingWrongContentOfExpectedSize() throws Exception {
        assertRetry(exchange -> send(exchange, new byte[content.length]));
    }

    private void assertRetry(HttpHandler failedDownload) throws Exception {
        pushWorkbooks();
        server.removeContext("/slow");
        server.createContext("/slow", failedDownload);
        assertThrows(IOException.class, () -> repo.read(WORKBOOK));
        assertFalse(Files.exists(cachedWorkbook));
        try (var files = Files.list(cachedWorkbook.getParent())) {
            assertEquals(0, files.count());
        }
        restoreConnection();
        assertArrayEquals(content, read(WORKBOOK));
        assertArrayEquals(content, read(WORKBOOK));
        assertEquals(1, downloads.get());
    }

    @Test
    void replacesIncompleteFileLeftByEarlierVersions() throws Exception {
        pushWorkbooks();
        Files.createDirectories(cachedWorkbook.getParent());
        Files.write(cachedWorkbook, Arrays.copyOf(content, content.length / 2));
        sendTheRest.countDown();
        assertArrayEquals(content, read(WORKBOOK));
        assertEquals(1, downloads.get());
    }

    @Test
    void retriesInterruptedDownloadWhenResolvingSaveConflict() throws Exception {
        var base = repo.check(TEXT).getVersion();
        var incoming = pushConflict("master");
        assertRetryWithoutReading(() -> {
            var data = TestGitUtils.createFileData(TEXT, "ours");
            data.setVersion(base);
            data.addAdditionalData(resolution(incoming));
            repo.save(data, IOUtils.toInputStream("ours"));
        });
    }

    @Test
    void retriesInterruptedDownloadWhenMergingBranches() throws Exception {
        assertRetryWithoutReading(prepareMerge());
    }

    @Test
    void savesTheSameWorkbookAfterInterruptedMerge() throws Exception {
        interrupt(prepareMerge());
        restoreConnection();
        var data = TestGitUtils.createFileData(WORKBOOK, "");
        data.setSize(content.length);
        repo.save(data, new ByteArrayInputStream(content));
        assertArrayEquals(content, Files.readAllBytes(cachedWorkbook));
    }

    private Executable prepareMerge() throws Exception {
        var ours = TestGitUtils.createFileData(TEXT, "ours");
        repo.save(ours, IOUtils.toInputStream("ours"));
        other.checkout().setCreateBranch(true).setName("incoming").call();
        var incoming = pushConflict("incoming");
        repo.forBranch("incoming").getLastRevision();
        return () -> repo.merge("incoming", ours.getAuthor(), resolution(incoming));
    }

    private String pushConflict(String branch) throws Exception {
        Files.writeString(other.getRepository().getWorkTree().toPath().resolve(TEXT), "theirs");
        writePointer(WORKBOOK, content);
        var incoming = TestGitUtils.commitAndPush(other, branch);
        repo.getLastRevision();
        return incoming.name();
    }

    private static ConflictResolveData resolution(String incoming) {
        var resolved = new FileItem(TEXT, IOUtils.toInputStream("resolved"));
        return new ConflictResolveData(incoming, List.of(resolved), "Resolve conflict");
    }

    private void interrupt(Executable operation) {
        server.removeContext("/slow");
        server.createContext("/slow", this::interruptDownload);
        assertThrows(IOException.class, operation);
        assertEquals(0, halfSent.getCount());
        assertFalse(Files.exists(cachedWorkbook));
    }

    private void restoreConnection() {
        server.removeContext("/slow");
        server.createContext("/slow", this::sendInTwoHalves);
        sendTheRest.countDown();
    }

    private void assertRetryWithoutReading(Executable operation) throws Exception {
        interrupt(operation);
        restoreConnection();
        assertDoesNotThrow(operation);
        try (var remote = Git.open(new File(root, "remote"))) {
            var db = remote.getRepository();
            var text = db.open(db.resolve("master:" + TEXT)).getBytes();
            assertEquals("resolved", new String(text, StandardCharsets.UTF_8));
            try (var input = db.open(db.resolve("master:" + WORKBOOK)).openStream()) {
                var pointer = LfsPointer.parseLfsPointer(input);
                assertEquals(content.length, pointer.getSize());
                assertEquals(HashingUtils.sha256Hex(content), pointer.getOid().name());
            }
        }
        assertEquals(1, downloads.get());
    }

    @Test
    void jgitBlobFilterRetriesAfterInterruptedDownload() throws Exception {
        pushWorkbooks();
        try (var git = repo.getClosableGit()) {
            var db = git.getRepository();
            var loader = db.open(db.resolve("master:" + WORKBOOK));
            var factory = LfsFactory.getInstance();
            interrupt(() -> factory.applySmudgeFilter(db, loader, null));
            restoreConnection();
            assertArrayEquals(content, factory.applySmudgeFilter(db, loader, null).getBytes());
        }
    }

    @Test
    void checkoutPreservesUnfilteredContentMatchingLfsPattern() throws Exception {
        Files.write(other.getRepository().getWorkTree().toPath().resolve(WORKBOOK), content);
        TestGitUtils.commitAndPush(other, "master");
        repo.getLastRevision();
        try (var git = repo.getClosableGit()) {
            git.reset().setMode(ResetCommand.ResetType.HARD).call();
            var workbook = git.getRepository().getWorkTree().toPath().resolve(WORKBOOK);
            assertArrayEquals(content, Files.readAllBytes(workbook));
        }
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
