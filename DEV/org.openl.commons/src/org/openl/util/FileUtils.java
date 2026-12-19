package org.openl.util;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 * A set of methods to work with a file system.
 *
 * @author Yury Molchan
 */
@Slf4j
public final class FileUtils {

    private FileUtils() {
        // Utility class
    }

    private static final int DEFAULT_BUFFER_SIZE = 8 * 1024 * 1024;

    // The wildcards of an Ant-style pattern: ?, *, **/ and **
    private static final int ONE_CHAR = -1;
    private static final int IN_FOLDER = -2;
    private static final int ANY_CHARS = -3;
    private static final int FOLDERS = -4;

    /**
     * Returns the path to the system temporary directory.
     *
     * @return the path to the system temporary directory.
     */
    public static String getTempDirectoryPath() {
        return System.getProperty("java.io.tmpdir");
    }

    /**
     * Copies the content into a temporary file only its owner can read, and returns that file. The
     * stream is left open for the caller to close. A failed copy deletes the partially written file
     * before the error is rethrown.
     *
     * <p>The copy stops as soon as the content is longer than {@code maxBytes} and reports it as
     * {@link ContentTooLargeException}, so content of an unknown length cannot fill the disk it is
     * copied to.
     *
     * @param content  the content to copy
     * @param prefix   the prefix of the file name
     * @param suffix   the suffix of the file name, or {@code null} for {@code .tmp}
     * @param maxBytes the largest content that may be copied
     * @return the path of the written file
     * @throws ContentTooLargeException when the content is longer than {@code maxBytes}
     */
    public static Path copyToPrivateTempFile(InputStream content, String prefix, String suffix,
                                             long maxBytes) throws IOException {
        Path file = FileTool.createTempFile(prefix, suffix);
        try {
            copyBounded(content, file, maxBytes);
        } catch (IOException e) {
            deleteQuietly(file);
            throw e;
        }
        return file;
    }

    /**
     * Copies the content into a file that exists already, such as one {@link FileTool#createTempFile} created, and
     * returns how many bytes it copied. The stream is left open for the caller to close, and so is the file to
     * delete on a failure.
     *
     * <p>The file keeps the permissions it was created with: it is written in place, where {@code Files.copy(...,
     * REPLACE_EXISTING)} would delete it and create a new one, which the default umask makes readable by every
     * local user. The copy stops as soon as the content is longer than {@code maxBytes} and reports it as
     * {@link ContentTooLargeException}, so content of an unknown length cannot fill the disk it is copied to.
     *
     * @param content  the content to copy
     * @param file     the file to write the content into
     * @param maxBytes the largest content that may be copied
     * @return the number of bytes copied
     * @throws ContentTooLargeException when the content is longer than {@code maxBytes}
     */
    public static long copyBounded(InputStream content, Path file, long maxBytes) throws IOException {
        try (OutputStream out = Files.newOutputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            long copied = 0;
            int read;
            while ((read = content.read(buffer)) != -1) {
                copied += read;
                if (copied > maxBytes) {
                    throw new ContentTooLargeException(maxBytes);
                }
                out.write(buffer, 0, read);
            }
            return copied;
        }
    }

    /**
     * Reports content that is longer than the copy of it may be.
     */
    public static class ContentTooLargeException extends IOException {

        /**
         * The largest content the copy would have accepted.
         */
        @Getter
        private final long maxBytes;

        ContentTooLargeException(long maxBytes) {
            super("The content is longer than " + maxBytes + " bytes.");
            this.maxBytes = maxBytes;
        }
    }

    /**
     * Copies a file to a new location preserving the file date.
     * <p>
     * This method copies the contents of the specified source file to the specified destination file. The directory
     * holding the destination file is created if it does not exist. If the destination file exists, then this method
     * will overwrite it.
     * <p>
     * <strong>Note:</strong> This method tries to preserve the file's last modified date/times using
     * {@link File#setLastModified(long)}, however it is not guaranteed that the operation will succeed. If the
     * modification operation fails, no indication is provided.
     *
     * @param src  an existing file to copy, must not be {@code null}
     * @param dest the new file, must not be {@code null}
     * @throws NullPointerException if source or destination is {@code null}
     * @throws IOException          if source or destination is invalid
     * @throws IOException          if an IO error occurs during copying
     */
    public static void copy(File src, File dest) throws IOException {
        copy(src, dest, List.of());
    }

    /**
     * Copies a file or a directory to a new location, as {@link #copy(File, File)} does, without the given files and
     * directories of the source.
     *
     * <p>A directory left out is not copied with any of its contents. The list leaves out only what a source directory
     * holds: a source file, or the source itself, is copied whatever the list names. A file or a directory left out
     * that lies outside the source changes nothing, and a relative path is read from the working directory, as
     * {@link File} reads it.
     *
     * @param src      an existing file or directory to copy
     * @param dest     the new file or directory
     * @param excluded the files and directories of the source not to copy
     * @throws IOException if source or destination is invalid, or if an IO error occurs during copying
     */
    public static void copy(File src, File dest, Collection<File> excluded) throws IOException {
        if (!src.exists()) {
            throw new FileNotFoundException("Source '%s' does not exist".formatted(src));
        }
        final var srcPath = src.getCanonicalPath();
        final var destPath = dest.getCanonicalPath();
        if (srcPath.equals(destPath)) {
            throw new IOException("Source '%s' and destination '%s' are the same".formatted(src, dest));
        }

        if (src.isDirectory()) {
            var skipped = new ArrayList<>(getLoopedDirectories(src, dest));
            for (var file : excluded) {
                skipped.add(file.getCanonicalPath());
            }
            doCopyDirectory(src, dest, skipped);
        } else {
            var destFile = dest;
            if (dest.isDirectory()) {
                destFile = new File(dest, src.getName());
            } else {
                var parentFile = dest.getParentFile();
                if (parentFile != null && !parentFile.mkdirs() && !parentFile.isDirectory()) {
                    throw new IOException("Destination '%s' directory cannot be created".formatted(parentFile));
                }
            }
            doCopyFile(src, destFile);
        }
    }

    /**
     * Collects nested directories which should be excluded for copying to prevent an infinity loop of copying.
     *
     * @param src  the source directory
     * @param dest the destination directory
     * @return the list of looped directories
     * @throws IOException if an I/O error occurs
     */
    private static Collection<String> getLoopedDirectories(File src, File dest) throws IOException {
        if (!dest.getCanonicalPath().startsWith(src.getCanonicalPath())) {
            return List.of();
        }
        Collection<String> looped = new ArrayList<>();
        var srcFiles = src.listFiles();
        if (srcFiles != null && srcFiles.length > 0) {
            for (File srcFile : srcFiles) {
                var copiedFile = new File(dest, srcFile.getName());
                if (srcFile.isDirectory()) {
                    looped.add(copiedFile.getCanonicalPath());
                }
            }
            if (!dest.exists()) {
                looped.add(dest.getCanonicalPath());
            }
        }
        return looped;
    }

    /**
     * Internal copy directory method.
     *
     * @param srcDir   the validated source directory, must not be {@code null}
     * @param destDir  the validated destination directory, must not be {@code null}
     * @param excluded the list of directories or files to exclude from the copy
     * @throws IOException if an error occurs
     */
    private static void doCopyDirectory(File srcDir, File destDir, Collection<String> excluded) throws IOException {
        var srcFiles = srcDir.listFiles();
        if (srcFiles == null) { // null if security restricted
            throw new IOException("Failed to list contents of " + srcDir);
        }
        createDirectory(destDir);

        // recurse copying
        for (File srcFile : srcFiles) {
            var dstFile = new File(destDir, srcFile.getName());
            if (!excluded.contains(srcFile.getCanonicalPath())) {
                if (srcFile.isDirectory()) {
                    doCopyDirectory(srcFile, dstFile, excluded);
                } else {
                    doCopyFile(srcFile, dstFile);
                }
            }
        }

        // Try to preserve file date
        if (!destDir.setLastModified(srcDir.lastModified())) {
            log.warn("Failed to set modified time to file '{}'.", destDir);
        }
    }

    private static void createDirectory(File dir) throws IOException {
        if (dir.exists()) {
            if (!dir.isDirectory()) {
                throw new IOException("Destination '%s' exists but is not a directory".formatted(dir));
            }
        } else if (!dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("Destination '%s' directory cannot be created".formatted(dir));
        }
    }

    /**
     * Internal copy file method.
     *
     * @param srcFile  the validated source file, must not be {@code null}
     * @param destFile the validated destination file, must not be {@code null}
     * @throws IOException if an error occurs
     */
    private static void doCopyFile(File srcFile, File destFile) throws IOException {
        if (destFile.exists() && destFile.isDirectory()) {
            throw new IOException("Destination '%s' exists but is a directory".formatted(destFile));
        }

        try (var fis = new FileInputStream(srcFile);
             var fos = new FileOutputStream(destFile);
             var input = fis.getChannel();
             var output = fos.getChannel()) {
            transfer(input, output, input.size());
        }

        if (srcFile.length() != destFile.length()) {
            throw new IOException("Failed to copy full contents from '%s' to '%s'".formatted(srcFile, destFile));
        }
        // Try to preserve file date
        if (!destFile.setLastModified(srcFile.lastModified())) {
            log.warn("Failed to set modified time to file '{}'.", destFile);
        }
    }

    /**
     * Copies the bytes of a file into another one, up to the size given.
     *
     * <p>A source that shrank while it is copied fails the copy at its end, instead of waiting forever for the missing
     * bytes or leaving a short copy that looks complete. Of a source that grew, only the size given is copied.
     *
     * @param input  the source, read from its current position
     * @param output the target, written from its start
     * @param size   the number of bytes the source had
     * @throws IOException if an error occurs, or if the source ends before the size given
     */
    static void transfer(FileChannel input, FileChannel output, long size) throws IOException {
        var pos = 0L;
        var copied = -1L;
        while (pos < size && copied != 0) {
            copied = output.transferFrom(input, pos, Math.min(DEFAULT_BUFFER_SIZE, size - pos));
            pos += copied;
        }
        if (pos != size) {
            throw new IOException("The source ended after %d bytes of %d".formatted(pos, size));
        }
    }

    /**
     * Deletes a path. If provided path is a directory, delete it and all sub-directories.
     *
     * @param root path to file or directory to delete, must not be {@code null}
     * @throws NullPointerException  if the directory is {@code null}
     * @throws FileNotFoundException if the file has not been found
     * @throws IOException           in case deletion is unsuccessful
     */
    public static void delete(Path root) throws IOException {
        if (!Files.exists(root)) {
            throw new FileNotFoundException("Path does not exist: " + root);
        }
        var theFirstException = new IOException[1];
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    if (theFirstException[0] == null) {
                        theFirstException[0] = e;
                    }
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) {
                try {
                    Files.deleteIfExists(dir);
                } catch (IOException e) {
                    if (theFirstException[0] == null) {
                        theFirstException[0] = e;
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });

        if (theFirstException[0] != null) {
            throw theFirstException[0];
        }
    }

    /**
     * Deletes a file, never throwing an exception. If file is a directory, delete it and all sub-directories.
     * <p/>
     * The difference between File.delete() and this method are:
     * <ul>
     * <li>A directory to be deleted does not have to be empty.</li>
     * <li>No exceptions are thrown when a file or directory cannot be deleted.</li>
     * </ul>
     *
     * @param file file or directory to delete, can be {@code null}
     */
    public static void deleteQuietly(File file) {
        if (file == null) {
            return;
        }
        try {
            delete(file.toPath());
        } catch (Exception ignored) {
            // ignore
        }
    }

    public static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            delete(path);
        } catch (Exception ignored) {
            // ignore
        }
    }

    /**
     * Gets the name minus the path from a full filename.
     * <p>
     * This method will handle a file in either Unix or Windows format. The text after the last forward or backslash is
     * returned.
     *
     * <pre>
     * a/b/c.txt --> c.txt
     * a.txt     --> a.txt
     * a/b/c     --> c
     * a/b/c/    --> ""
     * </pre>
     * <p>
     *
     * @param filename the filename to query, null returns null
     * @return the name of the file without the path, or an empty string if none exists
     */
    public static String getName(String filename) {
        if (filename == null) {
            return null;
        }
        var sep = getSeparatorIndex(filename);
        return filename.substring(sep + 1);
    }

    /**
     * Gets the base name, minus the full path and extension, from a full filename.
     * <p/>
     * This method will handle a file in either Unix or Windows format. The text after the last forward or backslash and
     * before the last dot is returned.
     *
     * <pre>
     * a/b/c.txt --> c
     * a.b.txt   --> a.b
     * a/b/c     --> c
     * a/b/c/    --> ""
     * </pre>
     * <p/>
     *
     * @param filename the filename to query, null returns null
     * @return the name of the file without the path, or an empty string if none exists
     */
    public static String getBaseName(String filename) {
        if (filename == null) {
            return null;
        }

        var dot = filename.lastIndexOf('.');
        var sep = getSeparatorIndex(filename);
        if (dot > sep) {
            return filename.substring(sep + 1, dot);
        }
        return filename.substring(sep + 1);
    }

    /**
     * Gets the extension of a filename.
     * <p>
     * This method returns the textual part of the filename after the last dot. There must be no directory separator
     * after the dot.
     *
     * <pre>
     * a/b/c.txt    --> txt
     * a.b.txt      --> txt
     * a/b.txt/c    --> ""
     * a/b/c        --> ""
     * </pre>
     * <p>
     *
     * @param filename the filename to retrieve the extension of.
     * @return the extension of the file or an empty string if none exists or {@code null} if the filename is
     * {@code null}.
     */
    public static String getExtension(String filename) {
        if (filename == null) {
            return null;
        }

        var dot = getExtensionIndex(filename);
        if (dot == -1) {
            return StringUtils.EMPTY;
        }
        return filename.substring(dot + 1);
    }

    /**
     * Removes the extension from a filename.
     * <p>
     * This method returns the textual part of the filename before the last dot. There must be no directory separator
     * after the dot.
     *
     * <pre>
     * foo.txt    --> foo
     * a\b\c.jpg  --> a\b\c
     * a\b\c      --> a\b\c
     * a.b\c      --> a.b\c
     * </pre>
     * <p>
     *
     * @param filename the filename to query, null returns null
     * @return the filename minus the extension
     */
    public static String removeExtension(String filename) {
        if (filename == null) {
            return null;
        }

        var dot = getExtensionIndex(filename);
        if (dot == -1) {
            return filename;
        }
        return filename.substring(0, dot);
    }

    private static int getSeparatorIndex(String filename) {
        var winSep = filename.lastIndexOf('\\');
        var unixSep = filename.lastIndexOf('/');
        return Math.max(winSep, unixSep);
    }

    private static int getExtensionIndex(String filename) {
        var dot = filename.lastIndexOf('.');
        if (dot == -1) {
            return -1;
        }
        var sep = getSeparatorIndex(filename);
        if (dot > sep) {
            return dot;
        }
        return -1;
    }

    /**
     * Checks if a path matches an Ant-style pattern.
     *
     * <p>{@code ?} matches one character other than {@code /}, {@code *} matches any characters other than
     * {@code /}, {@code **&#47;} matches zero or more whole folders, and {@code **} matches any characters. Every other
     * character matches itself. Backslashes of the pattern and of the path count as {@code /}.
     *
     * <p>The time of the match grows with the length of the pattern times the length of the path, whatever wildcards
     * the pattern holds, so a pattern taken from a project file cannot keep the caller busy.
     *
     * <p><b>Examples:</b>
     * <ul>
     * <li>{@code pathMatches("com/t?st.jsp", "com/test.jsp")} &rarr; {@code true}</li>
     * <li>{@code pathMatches("com/*.jsp", "com/index.jsp")} &rarr; {@code true}</li>
     * <li>{@code pathMatches("com/** /storage", "com/storage")} &rarr; {@code true}</li>
     * <li>{@code pathMatches("com/** /storage", "com/project/internal/storage")} &rarr; {@code true}</li>
     * <li>{@code pathMatches("com/** /storage", "com/project/storage")} &rarr; {@code true}</li>
     * <li>{@code pathMatches("com/t?st.jsp", "com/tast.jsp")} &rarr; {@code true}</li>
     * <li>{@code pathMatches("com/t?st.jsp", "com/toast.jsp")} &rarr; {@code false}</li>
     * <li>{@code pathMatches("com/*.jsp", "com/project/index.jsp")} &rarr; {@code false}</li>
     * <li>{@code pathMatches("com/** /storage", "com/mystorage")} &rarr; {@code false}</li>
     * </ul>
     */
    public static boolean pathMatches(String antPattern, String path) {
        if (antPattern == null || path == null) {
            throw new NullPointerException("Ant pattern and path must not be null");
        }
        var normalizedPath = path.replace('\\', '/');
        var tokens = antTokens(antPattern.replace('\\', '/'));
        // matched[j]: whether the tokens after the current one match the path from the position j to its end
        var matched = new boolean[normalizedPath.length() + 1];
        matched[normalizedPath.length()] = true;
        for (var t = tokens.length - 1; t >= 0; t--) {
            matched = matchToken(tokens[t], normalizedPath, matched);
        }
        return matched[0];
    }

    /**
     * The tokens of an Ant-style pattern: a character to match itself, or a wildcard code.
     */
    private static int[] antTokens(String antPattern) {
        var tokens = new int[antPattern.length()];
        var count = 0;
        var i = 0;
        while (i < antPattern.length()) {
            var c = antPattern.charAt(i);
            int token;
            if (c == '?') {
                token = ONE_CHAR;
            } else if (c != '*') {
                token = c;
            } else if (antPattern.startsWith("**/", i)) {
                token = FOLDERS;
                i += 2;
            } else if (antPattern.startsWith("**", i)) {
                token = ANY_CHARS;
                i++;
            } else {
                token = IN_FOLDER;
            }
            tokens[count++] = token;
            i++;
        }
        return Arrays.copyOf(tokens, count);
    }

    /**
     * Where the token followed by the rest of the pattern matches the path to its end, given where the rest does.
     */
    private static boolean[] matchToken(int token, String path, boolean[] rest) {
        var n = path.length();
        var matched = new boolean[n + 1];
        var folders = false;
        for (var j = n; j >= 0; j--) {
            var more = j < n;
            var c = more ? path.charAt(j) : '/';
            matched[j] = switch (token) {
                case ONE_CHAR -> more && c != '/' && rest[j + 1];
                case IN_FOLDER -> rest[j] || more && c != '/' && matched[j + 1];
                case ANY_CHARS -> rest[j] || more && matched[j + 1];
                case FOLDERS -> {
                    // Zero folders, or any characters up to a '/' the rest of the pattern follows
                    folders = folders || more && c == '/' && rest[j + 1];
                    yield rest[j] || folders;
                }
                default -> more && c == token && rest[j + 1];
            };
        }
        return matched;
    }
}
