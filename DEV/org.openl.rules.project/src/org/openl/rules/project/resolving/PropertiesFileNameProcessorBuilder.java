package org.openl.rules.project.resolving;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.net.URLClassLoader;

import org.jspecify.annotations.Nullable;

import org.openl.classloader.ClassLoaderUtils;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.util.CollectionUtils;
import org.openl.util.StringUtils;

public final class PropertiesFileNameProcessorBuilder {

    private static final String INSTANTIATION_FAILURE = "Failed to instantiate file name processor class '";

    private PropertiesFileNameProcessor processor;
    private URLClassLoader classLoader;

    public PropertiesFileNameProcessor build(
            ProjectDescriptor projectDescriptor) throws InvalidFileNameProcessorException,
            InvalidFileNamePatternException {
        return build(projectDescriptor, PropertyDefinitions.builtIn());
    }

    /**
     * Builds the processor of the file names of a project.
     *
     * @param definitions the definitions of the properties the patterns may name, the business properties of the
     *                    project included; a processor class of the project reads its patterns its own way
     */
    public PropertiesFileNameProcessor build(ProjectDescriptor projectDescriptor,
            PropertyDefinitions definitions) throws InvalidFileNameProcessorException, InvalidFileNamePatternException {
        if (processor != null) {
            throw new IllegalStateException("Processor is already built! Use a new builder.");
        }
        var patterns = projectDescriptor.getPropertiesFileNamePatterns();
        var prcClass = projectDescriptor.getPropertiesFileNameProcessor();

        if (isDefault(prcClass)) {
            processor = buildDefault(definitions, patterns);
        } else {
            var clazz = loadProcessorClass(getCustomClassLoader(projectDescriptor), prcClass);
            processor = newProcessor(clazz, prcClass, patterns);
        }
        return processor;
    }

    private static Class<PropertiesFileNameProcessor> loadProcessorClass(ClassLoader processorClassLoader,
            String prcClass) throws InvalidFileNameProcessorException {
        Class<PropertiesFileNameProcessor> clazz;
        try {
            clazz = (Class<PropertiesFileNameProcessor>) processorClassLoader.loadClass(prcClass);
        } catch (ClassNotFoundException e) {
            var message = "Properties file name processor class '" + prcClass + "' is not found.";
            throw new InvalidFileNameProcessorException(message, e);
        } catch (NoClassDefFoundError e) {
            var message = INSTANTIATION_FAILURE + prcClass + "'.";
            throw new InvalidFileNameProcessorException(message, e);
        }

        if (!PropertiesFileNameProcessor.class.isAssignableFrom(clazz)) {
            var message = "Failed to instantiate file name processor class '%s', because it is not an implementation of '%s' interface.".formatted(
                    prcClass,
                    PropertiesFileNameProcessor.class.getTypeName());
            throw new InvalidFileNameProcessorException(message);
        }
        return clazz;
    }

    private PropertiesFileNameProcessor newProcessor(Class<PropertiesFileNameProcessor> clazz,
                                                     String prcClass,
                                                     String[] patterns)
            throws InvalidFileNamePatternException, InvalidFileNameProcessorException {
        Constructor<PropertiesFileNameProcessor> declaredConstructor;
        try {
            declaredConstructor = clazz.getDeclaredConstructor(String.class);
        } catch (NoSuchMethodException e) {
            return newInstance(getDefaultConstructor(clazz, prcClass, e));
        }
        if (CollectionUtils.isEmpty(patterns)) {
            return buildCustom(declaredConstructor, (String) null);
        }
        return buildCustom(declaredConstructor, patterns);
    }

    private static Constructor<PropertiesFileNameProcessor> getDefaultConstructor(
            Class<PropertiesFileNameProcessor> clazz,
            String prcClass,
            NoSuchMethodException cause) throws InvalidFileNameProcessorException {
        try {
            return clazz.getDeclaredConstructor();
        } catch (NoSuchMethodException e1) {
            var message = INSTANTIATION_FAILURE + prcClass + "'. Constructor with 'String' argument or default constructor is not found.";
            throw new InvalidFileNameProcessorException(message, cause);
        }
    }

    /** Whether the project reads its file names with the processor of OpenL Tablets. */
    static boolean isDefault(@Nullable String prcClass) {
        return StringUtils.isBlank(prcClass)
                || "org.openl.rules.project.resolving.CWPropertyFileNameProcessor".equals(prcClass);
    }

    static PropertiesFileNameProcessor buildDefault(String... patterns) throws InvalidFileNamePatternException {
        return buildDefault(PropertyDefinitions.builtIn(), patterns);
    }

    /**
     * Builds the processor of OpenL Tablets for the patterns of a project.
     *
     * @param definitions the definitions of the properties of the project, its business properties included
     * @return the processor, or {@code null} when the project has no pattern
     */
    static @Nullable PropertiesFileNameProcessor buildDefault(PropertyDefinitions definitions,
                                                              String... patterns) throws InvalidFileNamePatternException {
        if (CollectionUtils.isNotEmpty(patterns)) {
            PropertiesFileNameProcessor[] processors = new PropertiesFileNameProcessor[patterns.length];
            for (var i = 0; i < patterns.length; i++) {
                processors[i] = new DefaultPropertiesFileNameProcessor(patterns[i], definitions);
            }

            return wrapProcessors(processors);
        }
        return null;
    }

    private PropertiesFileNameProcessor buildCustom(Constructor<PropertiesFileNameProcessor> procConstructor,
                                                    String... patterns) throws InvalidFileNamePatternException, InvalidFileNameProcessorException {
        PropertiesFileNameProcessor[] processors = new PropertiesFileNameProcessor[patterns.length];
        for (var i = 0; i < patterns.length; i++) {
            processors[i] = newInstance(procConstructor, patterns[i]);
        }

        return wrapProcessors(processors);
    }

    private PropertiesFileNameProcessor newInstance(Constructor<PropertiesFileNameProcessor> procConstructor,
                                                    Object... args) throws InvalidFileNamePatternException, InvalidFileNameProcessorException {
        try {
            return procConstructor.newInstance(args);
        } catch (InvocationTargetException e) {
            var targetException = e.getTargetException();
            if (targetException instanceof InvalidFileNamePatternException exception) {
                throw exception;
            }
            if (targetException instanceof RuntimeException exception) {
                throw exception;
            }
            var message = INSTANTIATION_FAILURE + procConstructor.getDeclaringClass()
                    .getTypeName() + "'. Unexpected exception is thrown, only InvalidFileNamePatternException is supported.";
            throw new InvalidFileNameProcessorException(message, e);
        } catch (Exception e) {
            var message = INSTANTIATION_FAILURE + procConstructor.getDeclaringClass()
                    .getTypeName() + "'.";
            throw new InvalidFileNameProcessorException(message, e);
        }
    }

    private static PropertiesFileNameProcessor wrapProcessors(PropertiesFileNameProcessor[] processors) {
        if (processors.length == 1) {
            return processors[0];
        }
        return modulePath -> {
            // choose the suitable pattern
            NoMatchFileNameException error = null;
            for (PropertiesFileNameProcessor prc : processors) {
                try {
                    return prc.process(modulePath);
                } catch (NoMatchFileNameException e) {
                    if (error != null) {
                        e.addSuppressed(error);
                    }
                    error = e;
                }
            }
            throw error;
        };
    }

    public void destroy() {
        if (classLoader != null) {
            ClassLoaderUtils.close(classLoader);
        }
    }

    protected ClassLoader getCustomClassLoader(ProjectDescriptor projectDescriptor) {
        var urls = projectDescriptor.getClassPathUrls();
        classLoader = new URLClassLoader(urls, Thread.currentThread().getContextClassLoader());
        return classLoader;
    }
}
