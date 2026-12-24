package org.openl.rules.repository.aws;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;
import software.amazon.awssdk.services.s3.model.DeleteMarkerEntry;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.model.S3Exception;

import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.Features;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Listener;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.common.ChangesMonitor;
import org.openl.rules.repository.common.RevisionGetter;
import org.openl.util.StringTool;
import org.openl.util.StringUtils;

@Slf4j
public class S3Repository implements Repository, Closeable {

    private static final String MODIFICATION_FILE = ".openl-settings/.modification";

    private static final Comparator<FileData> FILE_DATA_COMPARATOR = Comparator.comparing(FileData::getModifiedAt);

    @Setter
    private String serviceEndpoint;
    @Setter
    private String bucketName;
    @Setter
    private String regionName;
    @Setter
    private String accessKey;
    @Setter
    private String secretKey;
    @Setter
    private String sseAlgorithm;
    @Setter
    @Nullable
    private String sseKmsKeyId;
    @Setter
    private int listenerTimerPeriod = 10;

    private S3Encryption encryption = S3Encryption.NONE;
    private S3Client s3;
    private ChangesMonitor monitor;
    @Getter
    @Setter
    private String id;
    @Getter
    @Setter
    private String name;

    @Override
    public void close() {
        if (monitor != null) {
            monitor.release();
        }
        if (s3 != null) {
            s3.close();
            s3 = null;
        }
    }

    public void initialize() {
        encryption = S3Encryption.of(sseAlgorithm, sseKmsKeyId);
        var builder = S3Client.builder();
        if (!StringUtils.isBlank(serviceEndpoint)) {
            builder.endpointOverride(URI.create(serviceEndpoint)).region(Region.of(regionName))
                    .forcePathStyle(true);
        } else {
            builder.region(Region.of(regionName));
        }
        if (!StringUtils.isBlank(accessKey) && !StringUtils.isBlank(secretKey)) {
            builder.credentialsProvider(
                    StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)));
        } else {
            // The client closes the credentials it is given, so each repository builds its own.
            builder.credentialsProvider(DefaultCredentialsProvider.builder().build());
        }
        s3 = builder.build();

        try {
            createBucketIfAbsent();
            enableVersioning();
        } catch (SdkClientException e) {
            log.warn("Failed to initialize a repository", e);
        }

        monitor = new ChangesMonitor(new S3RevisionGetter(), listenerTimerPeriod);
    }

    private void createBucketIfAbsent() {
        try {
            s3.headBucket(it -> it.bucket(bucketName));
        } catch (NoSuchBucketException e) {
            log.debug(e.getMessage(), e);
            // If the bucket does not exist, create it
            s3.createBucket(it -> it.bucket(bucketName));
        }
    }

    private void enableVersioning() {
        try {
            var verResp = s3.getBucketVersioning(it -> it.bucket(bucketName));
            if (BucketVersioningStatus.ENABLED != verResp.status()) {
                putVersioningEnabled(verResp.status());
            }
        } catch (S3Exception | SdkClientException e) {
            // Possibly don't have permission
            log.warn("Cannot detect bucket versioning configuration: {}.", e.getMessage(), e);
        }
    }

    private void putVersioningEnabled(BucketVersioningStatus status) {
        try {
            s3.putBucketVersioning(it -> it.bucket(bucketName)
                    .versioningConfiguration(s -> s.status(BucketVersioningStatus.ENABLED)));
        } catch (S3Exception | SdkClientException e) {
            // Possibly don't have permission
            log.warn("Bucket versioning status: {}. Cannot enable versioning. Error message: {}",
                    status,
                    e.getMessage(), e);
        }
    }

    @Override
    public void validateConnection() throws IOException {
        try {
            // Check the connection
            s3.listObjectsV2(it -> it.bucket(bucketName));
        } catch (Exception e) {
            throw new IOException(e);
        }
        try {
            var verResp = s3.getBucketVersioning(it -> it.bucket(bucketName));
            if (!BucketVersioningStatus.ENABLED.equals(verResp.status())) {
                throw new IOException("Versioning for the bucket is not enabled");
            }
        } catch (S3Exception | SdkClientException e) {
            // Possibly don't have permission
            log.warn("Cannot detect bucket versioning configuration.", e);
        }
    }

    @Override
    public List<FileData> list(String path) throws IOException {
        try {
            List<FileData> result = new ArrayList<>();
            var request = ListObjectVersionsRequest.builder().bucket(bucketName).prefix(path);
            do {
                var response = s3.listObjectVersions(request.build());
                var versionSummaries = response.versions();
                for (var versionSummary : versionSummaries) {
                    if (Boolean.TRUE.equals(versionSummary.isLatest())) {
                        result.add(createFileData(versionSummary));
                    }
                }
                for (var deleteMarkers : response.deleteMarkers()) {
                    if (Boolean.TRUE.equals(deleteMarkers.isLatest())) {
                        result.add(createFileData(deleteMarkers));
                    }
                }

                request = nextPage(request, response);
            } while (request != null);

            return result;
        } catch (SdkException e) {
            throw new IOException(e);
        }
    }

    private FileData createFileData(ObjectVersion latest) {
        var data = new LazyFileData(s3, bucketName);
        data.setName(latest.key());
        data.setSize(latest.size());
        data.setModifiedAt(Date.from(latest.lastModified()));
        data.setVersion(latest.versionId());
        return data;
    }

    private FileData createFileData(DeleteMarkerEntry latest) {
        var data = new FileData();
        data.setName(latest.key());
        data.setModifiedAt(Date.from(latest.lastModified()));
        data.setVersion(latest.versionId());
        data.setDeleted(true);
        return data;
    }

    @Override
    public FileData check(String name) throws IOException {
        return findVersion(name,
                version -> Boolean.TRUE.equals(version.isLatest()) ? createFileData(version) : null,
                marker -> Boolean.TRUE.equals(marker.isLatest()) ? createFileData(marker) : null);
    }

    @Override
    public FileItem read(String name) throws IOException {
        try {
            var fileData = check(name);
            if (fileData == null || fileData.isDeleted()) {
                return null;
            }
            return new FileItem(fileData, new DrainableInputStream(doRead(name, fileData.getVersion())));
        } catch (SdkException e) {
            throw new IOException(e);
        }
    }

    private InputStream doRead(String name, String versionId) {
        return s3.getObject(it -> it.bucket(bucketName).key(name).versionId(versionId));
    }

    @Override
    public FileData save(FileData data, InputStream stream) throws IOException {
        try {
            doSave(data, stream);
            onModified();
            return check(data.getName());
        } catch (SdkException e) {
            throw new IOException(e);
        }
    }

    private void doSave(FileData data, InputStream stream) {

        s3.putObject(it -> it.bucket(bucketName)
                        .key(data.getName())
                        .metadata(createInsertFileMetadata(data))
                        .applyMutation(encryption::applyTo),
                RequestBody.fromInputStream(stream, data.getSize()));
    }

    private Map<String, String> createInsertFileMetadata(FileData data) {
        Map<String, String> userMetadata = new HashMap<>();

        userMetadata.put("Content-Type", "application/zip");

        String username = Optional.ofNullable(data.getAuthor()).map(UserInfo::getUsername).orElse(null);
        if (!StringUtils.isBlank(username)) {
            userMetadata.put(LazyFileData.METADATA_AUTHOR, StringTool.encodeURL(username));
        }

        if (!StringUtils.isBlank(data.getComment())) {
            userMetadata.put(LazyFileData.METADATA_COMMENT, StringTool.encodeURL(data.getComment()));
        }

        return userMetadata;
    }

    // Checking a saved file throws an IOException, which a stream lambda cannot pass on.
    @SuppressWarnings("java:S9391")
    @Override
    public List<FileData> save(List<FileItem> fileItems) throws IOException {
        try {
            changeEach(fileItems, fileItem -> doSave(fileItem.getData(), fileItem.getStream()));
            onModified();
        } catch (SdkException e) {
            throw new IOException(e);
        }
        List<FileData> result = new ArrayList<>();
        for (FileItem fileItem : fileItems) {
            result.add(check(fileItem.getData().getName()));
        }
        return result;
    }

    @Override
    public boolean delete(FileData data) throws IOException {
        try {
            s3.deleteObject(it -> it.bucket(bucketName).key(data.getName()));
            onModified();
            return true;
        } catch (SdkException e) {
            log.error(e.getMessage(), e);
            throw new IOException(e.getMessage(), e);
        }
    }

    @Override
    public boolean delete(List<FileData> data) throws IOException {
        if (data.isEmpty()) {
            return false;
        }
        try {
            changeEach(data, f -> s3.deleteObject(it -> it.bucket(bucketName).key(f.getName())));
            onModified();
        } catch (SdkException e) {
            log.error(e.getMessage(), e);
            throw new IOException(e.getMessage(), e);
        }
        return true;
    }

    @Override
    public void setListener(final Listener callback) {
        if (monitor != null) {
            monitor.setListener(callback);
        }
    }

    private final class S3RevisionGetter implements RevisionGetter {

        @Override
        public Object getRevision() {
            try {
                var fileData = check(MODIFICATION_FILE);
                if (fileData == null) {
                    log.warn("Failed to detect changes. '{}' is not found.", MODIFICATION_FILE);
                    return null;
                }
                String version = fileData.getVersion();
                return StringUtils.isBlank(version) || "null".equalsIgnoreCase(version)
                        ? fileData.getModifiedAt()
                        : version;
            } catch (Exception e) {
                log.warn(e.getMessage(), e);
                return null;
            }
        }
    }

    @Override
    public List<FileData> listHistory(String name) throws IOException {
        var result = new ArrayList<FileData>();
        // No version gives an answer, so all of them are walked
        findVersion(name, version -> {
            result.add(createFileData(version));
            return null;
        }, marker -> {
            result.add(createFileData(marker));
            return null;
        });
        result.sort(FILE_DATA_COMPARATOR);
        return result;
    }

    @Override
    public FileData checkHistory(String name, String version) throws IOException {
        return findVersion(name,
                found -> Objects.equals(found.versionId(), version) ? createFileData(found) : null,
                marker -> Objects.equals(marker.versionId(), version) ? createFileData(marker) : null);
    }

    @Override
    public FileItem readHistory(String name, String version) throws IOException {
        var data = findVersion(name,
                found -> Objects.equals(found.versionId(), version) ? createFileData(found) : null,
                marker -> null);
        try {
            return data == null ? null : new FileItem(data, new DrainableInputStream(doRead(name, version)));
        } catch (SdkException e) {
            throw new IOException(e);
        }
    }

    /**
     * Walks the versions and the deletions of the object, as the bucket lists them, until one gives an answer.
     *
     * <p>Only the object of the very name is walked, not the others whose names start with it.
     *
     * @param ofVersion  the answer a version gives, or {@code null} to walk on
     * @param ofDeletion the answer a deletion gives, or {@code null} to walk on
     * @return the first answer, or {@code null} when none gives one
     */
    private <T> @Nullable T findVersion(String name,
                                        Function<ObjectVersion, @Nullable T> ofVersion,
                                        Function<DeleteMarkerEntry, @Nullable T> ofDeletion) throws IOException {
        try {
            var request = ListObjectVersionsRequest.builder().bucket(bucketName).prefix(name);
            do {
                var response = s3.listObjectVersions(request.build());
                var found = first(response.versions(), ObjectVersion::key, name, ofVersion);
                if (found == null) {
                    found = first(response.deleteMarkers(), DeleteMarkerEntry::key, name, ofDeletion);
                }
                if (found != null) {
                    return found;
                }
                request = nextPage(request, response);
            } while (request != null);
            return null;
        } catch (SdkException e) {
            throw new IOException(e);
        }
    }

    private static <E, T> @Nullable T first(List<E> entries,
                                           Function<E, String> keyOf,
                                           String name,
                                           Function<E, @Nullable T> answer) {
        return entries.stream()
                .filter(entry -> keyOf.apply(entry).equals(name))
                .map(answer)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    @Override
    public boolean deleteHistory(FileData data) throws IOException {
        String fileName = data.getName();
        String version = data.getVersion();

        try {
            if (version == null) {
                deleteAllVersions(fileName);
            } else {
                s3.deleteObject(it -> it.bucket(bucketName).key(fileName).versionId(version));
            }
            onModified();
            return true;
        } catch (SdkException e) {
            log.error(e.getMessage(), e);
            throw new IOException(e.getMessage(), e);
        }
    }

    @Override
    public FileData copyHistory(String srcName, FileData destData, String version) throws IOException {
        try {

            var response = s3.copyObject(it -> it.sourceBucket(bucketName)
                    .sourceKey(srcName)
                    .sourceVersionId(version)
                    .destinationBucket(bucketName)
                    .destinationKey(destData.getName())
                    .applyMutation(encryption::applyTo));
            onModified();
            return checkHistory(destData.getName(), response.versionId());
        } catch (SdkException e) {
            throw new IOException(e);
        }
    }

    @Override
    public List<FileData> listFolders(String path) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<FileData> listFiles(String path, String version) {
        throw new UnsupportedOperationException();
    }

    @Override
    public FileData save(FileData folderData, Iterable<FileItem> files, ChangesetType changesetType) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Features supports() {
        return new FeaturesBuilder(this).build();
    }

    /**
     * Changes the objects of the items one by one.
     *
     * <p>When a change fails after an earlier one has changed the bucket, the modification marker is bumped still, so
     * that the listeners learn of the change. The failure is thrown then.
     */
    private <T> void changeEach(List<T> items, Consumer<T> change) {
        var changed = false;
        try {
            for (var item : items) {
                change.accept(item);
                changed = true;
            }
        } catch (RuntimeException e) {
            if (changed) {
                onModifiedAfter(e);
            }
            throw e;
        }
    }

    private void onModifiedAfter(RuntimeException failure) {
        try {
            onModified();
        } catch (RuntimeException e) {
            failure.addSuppressed(e);
        }
    }

    private void onModified() {
        // Create new version of modification marker file with new id
        var marker = s3.putObject(
                it -> it.bucket(bucketName).key(MODIFICATION_FILE).applyMutation(encryption::applyTo),
                RequestBody.empty());

        // Delete previous versions of modification marker file. The new one is written first, so the marker is
        // never missing, and the version S3 lists as the latest is kept: it is this marker, or the one another
        // instance has written since. A bucket without versioning gives no version id: the new marker has replaced
        // the old one.
        if (marker.versionId() != null) {
            deleteOldMarkerVersions();
        }

        // Invoke listener if exist
        if (monitor != null) {
            monitor.fireOnChange();
        }
    }

    /**
     * Deletes the old versions of the modification marker.
     *
     * <p>A failure is only logged. The change is already written and the marker is already bumped, so the versions
     * that are left are deleted after a later change.
     */
    private void deleteOldMarkerVersions() {
        try {
            deleteVersions(MODIFICATION_FILE, true);
        } catch (SdkException e) {
            log.warn("Failed to delete the old versions of '{}'.", MODIFICATION_FILE, e);
        }
    }

    private void deleteAllVersions(String name) {
        deleteVersions(name, false);
    }

    /**
     * Deletes the versions and the deletions of the object.
     *
     * @param keepLatest whether the version that S3 lists as the latest one is left
     */
    private void deleteVersions(String name, boolean keepLatest) {
        var listVersionsRequest = ListObjectVersionsRequest.builder().bucket(bucketName).prefix(name);
        do {
            var response = s3.listObjectVersions(listVersionsRequest.build());

            var versions = Stream.concat(
                            response.versions().stream()
                                    .filter(version -> version.key().equals(name))
                                    .filter(version -> !(keepLatest && Boolean.TRUE.equals(version.isLatest())))
                                    .map(ObjectVersion::versionId),
                            response.deleteMarkers().stream()
                                    .filter(deleteMarker -> deleteMarker.key().equals(name))
                                    .map(DeleteMarkerEntry::versionId))
                    .map(versionId -> ObjectIdentifier.builder().key(name).versionId(versionId).build())
                    .toList();
            if (!versions.isEmpty()) {
                var deleted = s3.deleteObjects(it -> it.bucket(bucketName).delete(d -> d.objects(versions)));
                if (deleted.hasErrors()) {
                    var error = deleted.errors().getFirst();
                    throw SdkClientException.create("Failed to delete the version '%s' of '%s': %s"
                            .formatted(error.versionId(), error.key(), error.message()));
                }
            }

            listVersionsRequest = nextPage(listVersionsRequest, response);
        } while (listVersionsRequest != null);
    }

    /**
     * Continues the listing of object versions from the end of the response.
     *
     * @return the request for the next page, or {@code null} if the response is the last page
     */
    private static ListObjectVersionsRequest.Builder nextPage(ListObjectVersionsRequest.Builder request,
                                                              ListObjectVersionsResponse response) {
        if (Boolean.TRUE.equals(response.isTruncated())) {
            request.keyMarker(response.nextKeyMarker());
            request.versionIdMarker(response.nextVersionIdMarker());
            return request;
        }
        return null;
    }
}
