package org.openl.rules.project.resolving;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.openl.engine.OpenLCompileManager;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.properties.PropertiesLoader;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.util.CollectionUtils;

/**
 * Reads the business properties a project declares from the name of the file of a module.
 *
 * <p>A project is resolved before its business properties are known, so a file name pattern that names one of them
 * is refused then. The pattern is read again when the module is compiled, with the properties of the project.
 *
 * @author Yury Molchan
 */
public final class BusinessFileNameProperties {

    private BusinessFileNameProperties() {
    }

    /**
     * Reads the file name of a module again with the business properties of its project.
     *
     * <p>The properties of the file name replace those the project was resolved with, and its error or warning. A
     * pattern that is still wrong stays an error of the module, and a file name that fits no pattern is a warning.
     *
     * <p>Nothing changes for a project that declares no business properties.
     *
     * <p>Nothing changes for a project with a file name processor of its own.
     *
     * @param project     the project of the module
     * @param module      the module to compile
     * @param definitions the definitions of the properties of the project, its business properties included
     * @param parameters  the parameters the module is compiled with; they are changed
     */
    public static void apply(ProjectDescriptor project,
                             Module module,
                             PropertyDefinitions definitions,
                             Map<String, Object> parameters) {
        var patterns = project.getPropertiesFileNamePatterns();
        if (!PropertiesFileNameProcessorBuilder.isDefault(project.getPropertiesFileNameProcessor())
                || definitions == PropertyDefinitions.builtIn() || CollectionUtils.isEmpty(patterns)) {
            return;
        }
        var path = module.getRulesRootPath();
        var errors = messages(parameters, OpenLCompileManager.ADDITIONAL_ERROR_MESSAGES_KEY);
        var warnings = messages(parameters, OpenLCompileManager.ADDITIONAL_WARN_MESSAGES_KEY);
        try {
            PropertiesFileNameProcessorBuilder.buildDefault(patterns).process(path);
        } catch (InvalidFileNamePatternException e) {
            errors.remove(e.getMessage());
        } catch (NoMatchFileNameException e) {
            warnings.remove(e.getMessage());
        }
        parameters.remove(PropertiesLoader.EXTERNAL_MODULE_PROPERTIES_KEY);
        try {
            var processor = PropertiesFileNameProcessorBuilder.buildDefault(definitions, patterns);
            parameters.put(PropertiesLoader.EXTERNAL_MODULE_PROPERTIES_KEY, processor.process(path));
        } catch (InvalidFileNamePatternException e) {
            errors.add(e.getMessage());
        } catch (NoMatchFileNameException e) {
            warnings.add(e.getMessage());
        }
    }

    /** Copies the messages of a module, which the modules compiled later must not get, and puts the copy back. */
    private static Set<String> messages(Map<String, Object> parameters, String key) {
        var copy = new LinkedHashSet<String>();
        if (parameters.get(key) instanceof Set<?> messages) {
            messages.forEach(message -> copy.add(String.valueOf(message)));
        }
        parameters.put(key, copy);
        return copy;
    }
}
