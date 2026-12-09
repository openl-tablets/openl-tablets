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
import java.util.stream.Stream;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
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
            monitor = null;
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
            builder.credentialsProvider(DefaultCredentialsProvider.create());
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
        } catch (SdkClientException e) {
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
        try {
            var request = ListObjectVersionsRequest.builder().bucket(bucketName).prefix(name);
            do {
                var response = s3.listObjectVersions(request.build());
                var versionSummaries = response.versions();
                for (var versionSummary : versionSummaries) {
                    if (Boolean.TRUE.equals(versionSummary.isLatest()) && Objects.equals(versionSummary.key(), name)) {
                        return createFileData(versionSummary);
                    }
                }
                for (var deleteMarker : response.deleteMarkers()) {
                    if (Boolean.TRUE.equals(deleteMarker.isLatest()) && Objects.equals(deleteMarker.key(), name)) {
                        return createFileData(deleteMarker);
                    }
                }
                request = nextPage(request, response);
            } while (request != null);

            return null;
        } catch (SdkClientException e) {
            throw new IOException(e);
        }
    }

    @Override
    public FileItem read(String name) throws IOException {
        try {
            var fileData = check(name);
            if (fileData == null || fileData.isDeleted()) {
                return null;
            }
            return new FileItem(fileData, new DrainableInputStream(doRead(name, null)));
        } catch (SdkClientException e) {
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
        } catch (SdkClientException e) {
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
            userMetadata.put(LazyFileData.METADATA_AUTHOR, LazyFileData.encode(username));
        }

        if (!StringUtils.isBlank(data.getComment())) {
            userMetadata.put(LazyFileData.METADATA_COMMENT, LazyFileData.encode(data.getComment()));
        }

        return userMetadata;
    }

    // Checking a saved file throws an IOException, which a stream lambda cannot pass on.
    @SuppressWarnings("java:S9391")
    @Override
    public List<FileData> save(List<FileItem> fileItems) throws IOException {
        try {
            changeEach(fileItems, fileItem -> doSave(fileItem.getData(), fileItem.getStream()));
        } catch (SdkClientException e) {
            throw new IOException(e);
        }
        onModified();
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
        } catch (SdkClientException e) {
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
        } catch (SdkClientException e) {
            log.error(e.getMessage(), e);
            throw new IOException(e.getMessage(), e);
        }
        onModified();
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
        try {
            List<FileData> result = new ArrayList<>();

            var request = ListObjectVersionsRequest.builder().bucket(bucketName).prefix(name);
            do {
                var response = s3.listObjectVersions(request.build());
                for (ObjectVersion version : response.versions()) {
                    if (version.key().equals(name)) {
                        result.add(createFileData(version));
                    }
                }
                for (DeleteMarkerEntry deleteMarkers : response.deleteMarkers()) {
                    if (deleteMarkers.key().equals(name)) {
                        result.add(createFileData(deleteMarkers));
                    }
                }
                request = nextPage(request, response);
            } while (request != null);

            result.sort(FILE_DATA_COMPARATOR);
            return result;
        } catch (SdkClientException e) {
            throw new IOException(e);
        }
    }

    @Override
    public FileData checkHistory(String name, String version) throws IOException {
        try {
            var request = ListObjectVersionsRequest.builder().bucket(bucketName).prefix(name);
            do {
                var response = s3.listObjectVersions(request.build());
                for (ObjectVersion versionSummary : response.versions()) {
                    if (versionSummary.key().equals(name) && versionSummary.versionId().equals(version)) {
                        return createFileData(versionSummary);
                    }
                }
                for (DeleteMarkerEntry deleteMarkers : response.deleteMarkers()) {
                    if (deleteMarkers.key().equals(name) && deleteMarkers.versionId().equals(version)) {
                        return createFileData(deleteMarkers);
                    }
                }
                request = nextPage(request, response);
            } while (request != null);

            return null;
        } catch (SdkClientException e) {
            throw new IOException(e);
        }
    }

    @Override
    public FileItem readHistory(String name, String version) throws IOException {
        try {
            var request = ListObjectVersionsRequest.builder().bucket(bucketName).prefix(name);
            do {
                var response = s3.listObjectVersions(request.build());
                for (var versionSummary : response.versions()) {
                    if (versionSummary.key().equals(name) && versionSummary.versionId().equals(version)) {
                        return new FileItem(checkHistory(name, version),
                                new DrainableInputStream(doRead(name, version)));
                    }
                }
                request = nextPage(request, response);
            } while (request != null);

            return null;
        } catch (SdkClientException e) {
            throw new IOException(e);
        }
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
        } catch (SdkClientException e) {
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
        } catch (SdkClientException e) {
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
        // Delete previous versions of modification marker file
        deleteAllVersions(MODIFICATION_FILE);

        // Create new version of modification marker file with new id
        s3.putObject(it -> it.bucket(bucketName).key(MODIFICATION_FILE).applyMutation(encryption::applyTo),
                RequestBody.empty());

        // Invoke listener if exist
        if (monitor != null) {
            monitor.fireOnChange();
        }
    }

    private void deleteAllVersions(String name) {
        var listVersionsRequest = ListObjectVersionsRequest.builder().bucket(bucketName).prefix(name);
        do {
            var response = s3.listObjectVersions(listVersionsRequest.build());

            var versions = Stream.concat(
                            response.versions().stream()
                                    .filter(version -> version.key().equals(name))
                                    .map(ObjectVersion::versionId),
                            response.deleteMarkers().stream()
                                    .filter(deleteMarker -> deleteMarker.key().equals(name))
                                    .map(DeleteMarkerEntry::versionId))
                    .map(versionId -> ObjectIdentifier.builder().key(name).versionId(versionId).build())
                    .toList();
            if (!versions.isEmpty()) {
                s3.deleteObjects(it -> it.bucket(bucketName).delete(d -> d.objects(versions)));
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
