package org.openl.util;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import lombok.Getter;
import org.slf4j.LoggerFactory;

/**
 * A set of methods to work with a file system.
 *
 * @author Yury Molchan
 */
public final class FileUtils {

    private FileUtils() {
        // Utility class
    }

    private static final int DEFAULT_BUFFER_SIZE = 8 * 1024 * 1024;

    /**
     * Returns the path to the system temporary directory.
     *
     * @return the path to the system temporary directory.
     */
    public static String getTempDirectoryPath() {
        return System.getProperty("java.io.tmpdir");
    }

    /**
     * Creates a temporary file readable and writable only by its owner, so other local users cannot
     * read what is written to it (Sonar java:S5443). On file systems without POSIX permissions the
     * per-user temporary directory is private already.
     *
     * @param prefix the prefix of the file name
     * @param suffix the suffix of the file name, or {@code null} for {@code .tmp}
     * @return the path of the created file
     */
    public static Path createPrivateTempFile(String prefix, String suffix) throws IOException {
        FileAttribute<?>[] permissions = FileSystems.getDefault().supportedFileAttributeViews().contains("posix")
                ? new FileAttribute<?>[]{
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))}
                : new FileAttribute<?>[0];
        return Files.createTempFile(prefix, suffix, permissions);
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
        Path file = createPrivateTempFile(prefix, suffix);
        try {
            copyBounded(content, file, maxBytes);
        } catch (IOException e) {
            deleteQuietly(file);
            throw e;
        }
        return file;
    }

    /**
     * Copies the content into a file that exists already, such as one {@link #createPrivateTempFile} created, and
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
            if (destPath.startsWith(srcPath)) {
                throw new IOException(
                        "Destination '%s' has the same path of the source '%s'".formatted(dest, src));
            }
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
            LoggerFactory.getLogger(FileUtils.class).warn("Failed to set modified time to file '{}'.", destDir);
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
            var size = input.size();
            var pos = 0L;
            while (pos < size) {
                pos += output.transferFrom(input, pos, DEFAULT_BUFFER_SIZE);
            }
        }

        if (srcFile.length() != destFile.length()) {
            throw new IOException("Failed to copy full contents from '%s' to '%s'".formatted(srcFile, destFile));
        }
        // Try to preserve file date
        if (!destFile.setLastModified(srcFile.lastModified())) {
            LoggerFactory.getLogger(FileUtils.class).warn("Failed to set modified time to file '{}'.", destFile);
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
     * <p>
     * This method uses the {@link #antPatternToRegex(String)} function to convert the Ant-style pattern
     * to a Java regex pattern and then performs the matching.
     * <p>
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

        // Normalize path separators to forward slashes
        var normalizedPath = path.replace('\\', '/');
        var normalizedPattern = antPattern.replace('\\', '/');

        // Convert Ant pattern to regex and match
        var regex = antPatternToRegex(normalizedPattern);
        return normalizedPath.matches(regex);
    }

    /**
     * Converts an Ant-style pattern to a Java regex pattern.
     * <p>
     * This method converts the following Ant-style wildcards to regex equivalents:
     * <ul>
     * <li>{@code ?} - matches exactly one character (except path separators) -&gt; {@code [^/]}</li>
     * <li>{@code *} - matches zero or more characters except path separators -&gt; {@code [^/]*}</li>
     * <li>{@code **&#47;} - matches zero or more whole folders -&gt; {@code (?:.*&#47;)?}</li>
     * <li>{@code **} - matches zero or more characters including path separators -&gt; {@code .*}</li>
     * </ul>
     * </p>
     *
     */
    private static String antPatternToRegex(String antPattern) {
        if (antPattern == null) {
            throw new NullPointerException("Ant pattern must not be null");
        }

        var regex = new StringBuilder();
        regex.append('^'); // Start of string

        var length = antPattern.length();
        var i = 0;
        while (i < length) {
            var c = antPattern.charAt(i);
            var consumed = 1;
            switch (c) {
                // ? matches exactly one character except path separator
                case '?' -> regex.append("[^/]");
                case '*' -> {
                    if (i + 1 < length && antPattern.charAt(i + 1) == '*') {
                        if (i + 2 < length && antPattern.charAt(i + 2) == '/') {
                            // **/ matches zero or more whole folders
                            regex.append("(?:.*/)?");
                            consumed = 3;
                        } else {
                            // ** matches zero or more characters including path separators
                            regex.append(".*");
                            consumed = 2;
                        }
                    } else {
                        // * matches zero or more characters except path separators
                        regex.append("[^/]*");
                    }
                }
                // Escape regex special characters
                case '.', '^', '$', '[', ']', '(', ')', '{', '}', '+', '|', '\\' -> regex.append('\\').append(c);
                // Regular character
                default -> regex.append(c);
            }
            i += consumed;
        }

        regex.append('$'); // End of string
        return regex.toString();
    }
}
