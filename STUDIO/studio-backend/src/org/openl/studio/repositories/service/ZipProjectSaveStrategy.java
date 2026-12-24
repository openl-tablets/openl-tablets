package org.openl.studio.repositories.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.AdditionalData;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.folder.FileAdaptor;
import org.openl.rules.repository.folder.FileChangesFromFolder;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.rules.webstudio.web.repository.upload.zip.ZipCharsetDetector;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.impl.FileMappingData;
import org.openl.rules.workspace.filter.PathFilter;
import org.openl.studio.common.validation.FileIntegrityValidator;
import org.openl.studio.projects.service.tables.UploadFormatting;
import org.openl.studio.repositories.model.CreateUpdateProjectModel;
import org.openl.util.FileTool;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;
import org.openl.util.StringUtils;
import org.openl.util.ZipUtils;

/**
 * Saves a project uploaded as a ZIP archive to a design repository, as one commit.
 *
 * <p>An archive that overwrites a project has its {@code .xlsx} files formatted with the OpenL table style while
 * tables are formatted on save: the archive is unpacked into a temporary folder, formatted there, and the folder is
 * committed in its place.
 *
 * <p>The ignored paths and the protected files of the archive are left out. An archive that overwrites a project
 * kept in folders keeps the protected files the project holds, such as its {@code pom.xml}.
 *
 * <p>A file of the archive is read no further than the size the archive records for it. An archive with a file that
 * unpacks to more is refused as a bad request, and nothing of it is saved.
 */
@Component
@RequiredArgsConstructor
public class ZipProjectSaveStrategy {

    private static final String ROOT_XLSX_MODULE_PATTERN = "*.xlsx";

    private final DesignTimeRepository designTimeRepository;
    @Qualifier("zipFilter")
    private final PathFilter zipFilter;
    private final ZipCharsetDetector zipCharsetDetector;
    private final UserManagementService userManagementService;
    private final UploadFormatting uploadFormatting;
    private final ProjectFiles projectFiles;

    public FileData save(Repository repository, CreateUpdateProjectModel model, Path zipArchive) throws IOException {
        var author = Optional.ofNullable(userManagementService.getUser(model.getAuthor()))
                .map(user -> new UserInfo(user.getUsername(), user.getEmail(), user.getDisplayName()))
                .orElse(new UserInfo(model.getAuthor()));
        var projectData = new FileData();
        projectData.setName(designPath(model));
        projectData.setComment(StringUtils.trimToEmpty(model.getComment()));
        projectData.setAuthor(author);
        if (repository.supports().mappedFolders()) {
            AdditionalData<FileMappingData> additionalData = new FileMappingData(projectData.getName(),
                    folderOf(repository, model));
            projectData.addAdditionalData(additionalData);
        }
        var adaptor = new ProjectDescriptorNameAdaptor(model.getProjectName());
        Predicate<Path> filter = p -> zipFilter.accept(p.toString());
        var charset = zipCharsetDetector.detectCharset(() -> Files.newInputStream(zipArchive));
        try (FileSystem fs = FileSystems.newFileSystem(ZipUtils.toJarURI(zipArchive),
                Map.of("encoding", charset.name()))) {

            final var root = fs.getPath("/");
            var generatedRulesXml = Files.exists(root.resolve(ProjectDescriptor.FILE_NAME))
                    ? Optional.<byte[]>empty()
                    : Optional.of(rulesXml(root, filter, model.getProjectName()));
            var kept = model.isOverwrite() && repository.supports().folders()
                    ? protectedFilesOf(repository, projectData.getName())
                    : List.<FileItem>of();
            var stage = model.isOverwrite() ? formattedStage(root, filter, adaptor, generatedRulesXml) : null;
            if (stage == null) {
                return save(repository, projectData, root, filter, generatedRulesXml, kept, adaptor);
            }
            try {
                // The stage holds the project as it is saved: the files the filter keeps, the descriptor named.
                return save(repository, projectData, stage, file -> true, Optional.empty(), kept);
            } finally {
                FileUtils.deleteQuietly(stage);
            }
        } catch (IOException | RuntimeException e) {
            FileIntegrityValidator.refuseOversizedEntry(e);
            throw e;
        }
    }

    /**
     * Opens a file of the archive, read no further than the size the archive records for it.
     */
    private static InputStream openBounded(Path file) throws IOException {
        return FileIntegrityValidator.boundedEntry(file.toString(), Files.size(file), Files.newInputStream(file));
    }

    /**
     * The files under a folder of the archive, each read no further than the size the archive records for it.
     */
    private static FileChangesFromFolder boundedChanges(Path projectRoot,
                                                        String folderTo,
                                                        Predicate<Path> filter,
                                                        FileAdaptor... adaptors) throws IOException {
        return new FileChangesFromFolder(projectRoot, folderTo, filter, adaptors) {
            @Override
            protected InputStream read(Path path) throws IOException {
                return openBounded(path);
            }
        };
    }

    /**
     * The folder the project of the model is saved to, as its access list is kept.
     */
    public String folderOf(Repository repository, CreateUpdateProjectModel model) {
        return repository.supports().mappedFolders() ? model.getFullPath() : designPath(model);
    }

    private String designPath(CreateUpdateProjectModel model) {
        return designTimeRepository.getRulesLocation() + model.getProjectName();
    }

    /**
     * The protected files a project holds, which a save that overwrites it keeps: a full save deletes every file it
     * is not given.
     */
    private List<FileItem> protectedFilesOf(Repository repository, String projectFolder) throws IOException {
        var prefix = projectFolder + "/";
        var kept = new ArrayList<FileItem>();
        var protectedNames = repository.list(prefix).stream()
                .map(FileData::getName)
                .filter(name -> projectFiles.isProtected(name.substring(prefix.length())))
                .toList();
        for (var name : protectedNames) {
            var item = repository.read(name);
            if (item != null) {
                try (var content = item.getStream()) {
                    kept.add(new FileItem(name, new ByteArrayInputStream(content.readAllBytes())));
                }
            }
        }
        return kept;
    }

    private static FileData save(Repository repository,
                                 FileData projectData,
                                 Path projectRoot,
                                 Predicate<Path> filter,
                                 Optional<byte[]> generatedRulesXml,
                                 List<FileItem> kept,
                                 FileAdaptor... adaptors) throws IOException {
        if (repository.supports().folders()) {
            try (var changes = boundedChanges(projectRoot, projectData.getName(), filter, adaptors)) {
                var added = new ArrayList<>(kept);
                generatedRulesXml.ifPresent(rulesXml -> added.add(new FileItem(
                        projectData.getName() + "/" + ProjectDescriptor.FILE_NAME, new ByteArrayInputStream(rulesXml))));
                return repository.save(projectData, appended(changes, added), ChangesetType.FULL);
            }
        }
        return saveAsArchive(repository, projectData, projectRoot, filter, generatedRulesXml, adaptors);
    }

    /**
     * The project of the archive unpacked into a temporary folder, with its {@code .xlsx} files formatted, or
     * {@code null} when none of its files is formatted.
     */
    private @Nullable Path formattedStage(Path projectRoot, Predicate<Path> filter, FileAdaptor adaptor,
                                          Optional<byte[]> generatedRulesXml) throws IOException {
        List<String> files;
        try (var walk = Files.walk(projectRoot)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(filter)
                    .map(file -> projectRoot.relativize(file).toString())
                    .toList();
        }
        if (!uploadFormatting.formats(files)) {
            return null;
        }
        var stage = FileTool.createTempDirectory("openl-upload-");
        try {
            for (var file : files) {
                var source = projectRoot.resolve(file);
                var target = stage.resolve(file);
                Files.createDirectories(target.getParent());
                try (var content = adaptor.accept(source)
                        ? adaptor.apply(openBounded(source))
                        : openBounded(source)) {
                    Files.copy(content, target);
                }
            }
            if (generatedRulesXml.isPresent()) {
                Files.write(stage.resolve(ProjectDescriptor.FILE_NAME), generatedRulesXml.orElseThrow());
            }
            uploadFormatting.formatStaged(stage, files);
            return stage;
        } catch (IOException | RuntimeException e) {
            FileUtils.deleteQuietly(stage);
            throw e;
        }
    }

    private static FileData saveAsArchive(Repository repository,
                                          FileData projectData,
                                          Path projectRoot,
                                          Predicate<Path> filter,
                                          Optional<byte[]> generatedRulesXml,
                                          FileAdaptor... adaptors) throws IOException {
        Path tmp = FileTool.createTempFile(FileUtils.getBaseName(projectData.getName()), ".zip");
        try {
            try (var zos = new ZipOutputStream(Files.newOutputStream(tmp))) {
                try (var changes = boundedChanges(projectRoot, StringUtils.EMPTY, filter, adaptors)) {
                    for (FileItem fileItem : changes) {
                        var name = fileItem.getData().getName();
                        if (name.charAt(0) == '/') {
                            name = name.substring(1);
                        }
                        var entry = new ZipEntry(name);
                        zos.putNextEntry(entry);
                        var is = fileItem.getStream();
                        if (is != null) {
                            is.transferTo(zos);
                            IOUtils.closeQuietly(is);
                        }
                    }
                }
                if (generatedRulesXml.isPresent()) {
                    zos.putNextEntry(new ZipEntry(ProjectDescriptor.FILE_NAME));
                    zos.write(generatedRulesXml.orElseThrow());
                }
            }
            try (InputStream is = Files.newInputStream(tmp)) {
                repository.save(projectData, is);
                return repository.check(projectData.getName());
            }
        } finally {
            FileUtils.deleteQuietly(tmp);
        }
    }

    private static Iterable<FileItem> appended(Iterable<FileItem> changes, List<FileItem> added) {
        if (added.isEmpty()) {
            return changes;
        }
        return () -> Stream.concat(StreamSupport.stream(changes.spliterator(), false), added.stream()).iterator();
    }

    private static byte[] rulesXml(Path projectRoot, Predicate<Path> filter, String projectName) throws IOException {
        var modules = new ArrayList<Module>();
        modules.add(module(ROOT_XLSX_MODULE_PATTERN));
        try (var files = Files.list(projectRoot)) {
            files.filter(Files::isRegularFile)
                    .filter(filter)
                    .map(Path::getFileName)
                    .map(Path::toString)
                    .filter(FileTypeHelper::isExcelFile)
                    .filter(fileName -> !fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx"))
                    .map(ZipProjectSaveStrategy::module)
                    .forEach(modules::add);
        }
        var descriptor = new ProjectDescriptor();
        descriptor.setName(projectName);
        descriptor.setModules(modules);
        return descriptor.toBytes();
    }

    private static Module module(String path) {
        var module = new Module();
        module.setRulesRootPath(path);
        return module;
    }
}
