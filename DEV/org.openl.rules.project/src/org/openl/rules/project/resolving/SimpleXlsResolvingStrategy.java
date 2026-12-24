package org.openl.rules.project.resolving;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.TreeMap;

import lombok.extern.slf4j.Slf4j;

import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;

/**
 * Resolver for simple OpenL project with only xls file.
 * <p/>
 * ProjectDescriptor will be created with modules for each xls.
 *
 * @author PUdalau
 */
@Slf4j
public class SimpleXlsResolvingStrategy implements ResolvingStrategy {


    @Override
    public boolean isRulesProject(Path folder) {
        if (!Files.isDirectory(folder)) {
            return false;
        }
        try {
            final boolean isExcelFile;
            try (var stream = Files.walk(folder, 1)) {
                isExcelFile = stream.anyMatch(this::isExcelFile);
            }
            if (isExcelFile) {
                log.debug("Project in {} folder has been resolved as simple xls project.", folder);
            } else {
                log.debug(
                        "Simple xls strategy has failed to resolve project folder: there is no excel files in the folder '{}'.",
                        folder);
            }
            return isExcelFile;
        } catch (IOException e) {
            log.debug(e.getMessage(), e);
        }
        return false;
    }

    /**
     * Describes the folder as a project with a module per Excel file of the folder, named after the file without its
     * extension.
     *
     * <p>Of the files that give one module name, such as {@code Rules.xls}, {@code Rules.xlsm} and
     * {@code Rules.xlsx}, the first one by its file name gives the module: {@code Rules.xls} here, then
     * {@code Rules.xlsm}. The others are skipped with an error in the log.
     */
    @Override
    public ProjectDescriptor resolveProject(Path folder) throws ProjectResolvingException {
        var modules = new TreeMap<String, Module>();
        try {
            var project = createDescriptor(folder);
            var files = new ArrayList<Path>();
            Files.walkFileTree(folder, EnumSet.noneOf(FileVisitOption.class), 1, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path f, BasicFileAttributes attrs) throws IOException {
                    final var fileName = f.getFileName().toString();
                    if (!Files.isHidden(f) && attrs.isRegularFile() && FileTypeHelper.isExcelFile(fileName)) {
                        files.add(f);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
            // the order of the files in a folder depends on the file system
            files.sort(Comparator.comparing(f -> f.getFileName().toString()));
            for (var f : files) {
                var name = FileUtils.removeExtension(f.getFileName().toString());
                var relativePath = project.getProjectFolder().relativize(f.toRealPath().toAbsolutePath()).toString();
                var module = modules.putIfAbsent(name, createModule(project, relativePath, name));
                if (module != null) {
                    log.error("The file '{}' in the folder '{}' is skipped: the file '{}' gives the module '{}'.",
                            relativePath,
                            folder,
                            module.getRulesRootPath(),
                            name);
                }
            }
            project.setModules(new ArrayList<>(modules.values()));
            return project;
        } catch (IOException e) {
            throw new ProjectResolvingException(e);
        }
    }

    private Module createModule(ProjectDescriptor project, String rootPath, String name) {
        var module = new Module();
        module.setProject(project);
        module.setRulesRootPath(rootPath);
        module.setName(name);
        return module;
    }

    private ProjectDescriptor createDescriptor(Path folder) throws IOException {
        var project = new ProjectDescriptor();
        project.setProjectFolder(folder.toRealPath());
        var fileName = folder.getFileName();
        if (fileName != null) {
            project.setName(fileName.toString());
        } else {
            project.setName(FileUtils.getName(folder.getFileSystem().toString()));
        }
        return project;
    }

    private boolean isExcelFile(Path path) {
        try {
            if (!Files.isHidden(path)) {
                BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
                return attrs.isRegularFile() && FileTypeHelper.isExcelFile(path.getFileName().toString());
            }
        } catch (IOException e) {
            log.debug(e.getMessage(), e);
        }
        return false;
    }
}
