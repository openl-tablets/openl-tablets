package org.openl.rules.repository.git;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;
import org.eclipse.jgit.attributes.Attribute;
import org.eclipse.jgit.attributes.FilterCommand;
import org.eclipse.jgit.attributes.FilterCommandRegistry;
import org.eclipse.jgit.lfs.BuiltinLFS;
import org.eclipse.jgit.lfs.Lfs;
import org.eclipse.jgit.lfs.LfsBlobLoader;
import org.eclipse.jgit.lfs.LfsPointer;
import org.eclipse.jgit.lfs.SmudgeFilter;
import org.eclipse.jgit.lfs.lib.AnyLongObjectId;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.util.LfsFactory;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.util.HashingUtils;

/**
 * Shares verified Git LFS downloads between direct reads, checkouts and merges.
 * A failed download leaves no partial file for the next operation. A cached file of the wrong size is downloaded again.
 */
@NullMarked
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class LfsDownloads extends LfsFactory {

    private static final Map<Repository, Map<String, Lock>> LOCKS = new WeakHashMap<>();

    @SuppressWarnings("UnusedMethod") // Lombok excludes this signature from delegation.
    private interface Smudge {
        ObjectLoader applySmudgeFilter(Repository repository, ObjectLoader loader, @Nullable Attribute attribute)
                throws IOException;
    }

    @Delegate(excludes = Smudge.class)
    private final LfsFactory builtin;

    static synchronized void register() {
        if (getInstance() instanceof LfsDownloads) {
            return;
        }
        BuiltinLFS.register();
        setInstance(new LfsDownloads(getInstance()));
        // Checkout runs a filter command directly, bypassing LfsFactory.applySmudgeFilter.
        var command = Constants.BUILTIN_FILTER_PREFIX + org.eclipse.jgit.lfs.lib.Constants.ATTR_FILTER_DRIVER_PREFIX
                + Constants.ATTR_FILTER_TYPE_SMUDGE;
        FilterCommandRegistry.register(command, CheckoutFilter::new);
    }

    private static final class CheckoutFilter extends FilterCommand {
        private final Repository repository;

        private CheckoutFilter(Repository repository, InputStream input, OutputStream output) {
            super(input, output);
            this.repository = repository;
        }

        @Override
        public int run() throws IOException {
            try (var source = new BufferedInputStream(in); var target = out) {
                var pointer = LfsPointer.parseLfsPointer(source);
                if (pointer == null) {
                    source.transferTo(target);
                } else {
                    try (var content = load(repository, pointer).openStream()) {
                        content.transferTo(target);
                    }
                }
            }
            return -1;
        }
    }

    @Override
    public ObjectLoader applySmudgeFilter(Repository repository, ObjectLoader loader, @Nullable Attribute attribute)
            throws IOException {
        if (isEnabled(repository)
                && (attribute == null || ConfigConstants.CONFIG_SECTION_LFS.equals(attribute.getValue()))) {
            return load(repository, loader);
        }
        return loader;
    }

    static ObjectLoader load(Repository repository, ObjectLoader loader) throws IOException {
        LfsPointer pointer;
        try (var stream = loader.openStream()) {
            pointer = LfsPointer.parseLfsPointer(stream);
        }
        return pointer == null ? loader : load(repository, pointer);
    }

    private static synchronized Lock lockFor(Repository repository, LfsPointer pointer) {
        return LOCKS.computeIfAbsent(repository, ignored -> new HashMap<>())
                .computeIfAbsent(pointer.getOid().name(), ignored -> new ReentrantLock());
    }

    private static ObjectLoader load(Repository repository, LfsPointer pointer) throws IOException {
        var lock = lockFor(repository, pointer);
        lock.lock();
        try {
            var file = new Lfs(repository).getMediaFile(pointer.getOid());
            if (Files.exists(file)) {
                var cached = new LfsBlobLoader(file);
                if (cached.getSize() == pointer.getSize()) {
                    return cached;
                }
                Files.delete(file);
            }
            downloadLfsFile(repository, pointer, file);
            return new LfsBlobLoader(file);
        } finally {
            lock.unlock();
        }
    }

    /** Only a download that matches the size and SHA-256 of the pointer becomes visible to readers. */
    private static void downloadLfsFile(Repository repository, LfsPointer pointer, Path file)
            throws IOException {
        // JGit writes directly to the path supplied by Lfs, even when the transfer fails midway.
        var temporary = file.resolveSibling(UUID.randomUUID() + ".part");
        var staging = new Lfs(repository) {
            @Override
            public Path getMediaFile(AnyLongObjectId id) {
                return temporary;
            }
        };
        try {
            // SmudgeFilter checks the byte count against the pointer.
            SmudgeFilter.downloadLfsResource(staging, repository, pointer);
            try (var input = Files.newInputStream(temporary)) {
                if (!pointer.getOid().name().equals(HashingUtils.sha256Hex(input))) {
                    throw new IOException("SHA-256 mismatch for Git LFS object " + pointer.getOid().name());
                }
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
