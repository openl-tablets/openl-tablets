package org.openl.rules.project.resolving;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import jakarta.xml.bind.JAXBException;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.engine.OpenLCompileManager;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ModuleNames;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.properties.PropertiesLoader;
import org.openl.util.StringUtils;

@Slf4j
public class ProjectDescriptorBasedResolvingStrategy implements ResolvingStrategy {

    @Override
    public boolean isRulesProject(Path folder) {
        var descriptorFile = folder.resolve(ProjectDescriptor.FILE_NAME);
        if (Files.exists(descriptorFile)) {
            log.debug("Project in folder '{}' has been resolved as project descriptor based project.",
                    descriptorFile);
            return true;
        }
        log.debug(
                "Project descriptor based strategy is failed to resolve project folder '{}': there is no file '{}' in the folder.",
                descriptorFile,
                ProjectDescriptor.FILE_NAME);
        return false;
    }

    @Override
    public ProjectDescriptor resolveProject(Path folder) throws ProjectResolvingException {
        return resolveProject(folder, file -> false);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A descriptor file that is missing or not valid, such as one deleted or still being written by another
     * program, is told by an {@link InvalidProjectDescriptorException} whose message names the file and the reason.
     */
    @Override
    public ProjectDescriptor resolveProject(Path folder, Predicate<Path> ignored) throws ProjectResolvingException {
        var declared = readDescriptor(folder);
        var globalErrorMessages = new LinkedHashSet<String>();
        var propertiesFileNameProcessorBuilder = new PropertiesFileNameProcessorBuilder();
        try {
            var projectDescriptor = declared.expand(ignored);
            var globalWarnMessages = new LinkedHashSet<>(dropModulesWithoutPath(projectDescriptor));
            var processor = buildProcessor(propertiesFileNameProcessorBuilder, projectDescriptor, globalErrorMessages);
            globalErrorMessages.addAll(ModuleNames.duplicates(projectDescriptor.getModules()));

            if ("org.openl.rules.project.resolving.CWPropertyFileNameProcessor"
                    .equals(projectDescriptor.getPropertiesFileNameProcessor())) {
                globalWarnMessages.add(
                        "CWPropertyFileNameProcessor is deprecated. 'CW' keyword support for 'state' property is moved to the default property processor. Remove declaration of this class from 'rules.xml'.");
            }
            for (Module module : projectDescriptor.getModules()) {
                setModuleProperties(module,
                        processor,
                        projectDescriptor.getPropertiesFileNameProcessor(),
                        globalErrorMessages,
                        globalWarnMessages);
            }
            return projectDescriptor;
        } catch (Exception e) {
            throw new ProjectResolvingException("Failed to read project descriptor.", e);
        } finally {
            propertiesFileNameProcessorBuilder.destroy();
        }
    }

    /**
     * Leaves out the modules that declare no path, which have no file to compile, as {@code rules.xml} is written
     * without them.
     *
     * @return a warning for each module left out
     */
    private static List<String> dropModulesWithoutPath(ProjectDescriptor projectDescriptor) {
        var warnings = new ArrayList<String>();
        var modules = new ArrayList<Module>();
        for (var module : projectDescriptor.getModules()) {
            if (StringUtils.isNotBlank(module.getRulesRootPath())) {
                modules.add(module);
            } else if (StringUtils.isBlank(module.getName())) {
                warnings.add("A module without 'rules-root' path in 'rules.xml' is skipped.");
            } else {
                warnings.add("Module '%s' without 'rules-root' path in 'rules.xml' is skipped."
                        .formatted(module.getName()));
            }
        }
        if (!warnings.isEmpty()) {
            projectDescriptor.setModules(modules);
        }
        return warnings;
    }

    private static ProjectDescriptor readDescriptor(Path folder) throws ProjectResolvingException {
        try {
            return ProjectDescriptor.load(folder);
        } catch (NoSuchFileException e) {
            throw new InvalidProjectDescriptorException(
                    "Project descriptor is not found. File '" + ProjectDescriptor.FILE_NAME + "' is missed.",
                    e);
        } catch (IOException e) {
            throw e.getCause() instanceof JAXBException
                    ? new InvalidProjectDescriptorException(e.getMessage(), e)
                    : new ProjectResolvingException(e.getMessage(), e);
        }
    }

    /**
     * Builds the processor of the file names the project declares.
     *
     * @return the processor, or {@code null} when it cannot be built; the reason is then added to the error messages
     */
    private static @Nullable PropertiesFileNameProcessor buildProcessor(PropertiesFileNameProcessorBuilder builder,
                                                                        ProjectDescriptor projectDescriptor,
                                                                        Set<String> errorMessages) {
        try {
            return builder.build(projectDescriptor);
        } catch (Exception e) {
            errorMessages.add(e.getMessage());
            return null;
        }
    }

    /**
     * Sets the properties a module is compiled with: the table properties its file name gives and the messages to
     * report for it.
     *
     * @param module         the module to set the properties of
     * @param processor      the processor of the file names, or {@code null} when the project has none
     * @param processorClass the class of the custom processor of the file names the project declares, if any
     * @param errorMessages  the error messages of the whole project
     * @param warnMessages   the warning messages of the whole project
     */
    private static void setModuleProperties(Module module,
                                            @Nullable PropertiesFileNameProcessor processor,
                                            @Nullable String processorClass,
                                            Set<String> errorMessages,
                                            Set<String> warnMessages) {
        var moduleErrorMessages = new HashSet<>(errorMessages);
        var moduleWarnMessages = new HashSet<>(warnMessages);
        if (module.getMethodFilter() != null
                && (!module.getMethodFilter().getIncludes().isEmpty()
                || !module.getMethodFilter().getExcludes().isEmpty())) {
            moduleWarnMessages.add(
                    "'method-filter' in the module '" + module.getName() + "' is deprecated. Use 'exposed-methods' at the project level instead.");
        }
        var params = new HashMap<String, Object>();
        if (processor != null) {
            try {
                var tableProperties = processor.process(module.getRulesRootPath());
                params.put(PropertiesLoader.EXTERNAL_MODULE_PROPERTIES_KEY, tableProperties);
            } catch (NoMatchFileNameException e) {
                moduleWarnMessages.add(e.getMessage());
            } catch (Exception | LinkageError e) {
                moduleErrorMessages.add("Custom file name processor '%s' failed to process '%s': %s"
                        .formatted(processorClass, module.getRulesRootPath(), e));
            }
        }
        params.put(OpenLCompileManager.ADDITIONAL_ERROR_MESSAGES_KEY, moduleErrorMessages);
        params.put(OpenLCompileManager.ADDITIONAL_WARN_MESSAGES_KEY, moduleWarnMessages);
        module.setProperties(params);
    }
}
