package org.openl.rules.project.resolving;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Objects;

import org.openl.CompiledOpenClass;
import org.openl.rules.project.model.ProjectDescriptor;

public class ProjectResourceLoader {
    private static final ProjectResource[] EMPTY_ARRAY = new ProjectResource[0];

    private final CompiledOpenClass compiledOpenClass;
    private final ProjectDescriptor projectDescriptor;

    public ProjectResourceLoader(ProjectDescriptor projectDescriptor, CompiledOpenClass compiledOpenClass) {
        this.projectDescriptor = Objects.requireNonNull(projectDescriptor, "projectDescriptor cannot be null");
        this.compiledOpenClass = Objects.requireNonNull(compiledOpenClass, "compiledOpenClass cannot be null");
    }

    public ProjectResource[] loadResource(String name, boolean includeDependencies) {
        var urls = projectDescriptor.getClassPathUrls();
        if (includeDependencies) {
            var classloader = compiledOpenClass.getClassLoader();
            if (classloader instanceof URLClassLoader urlClassLoader) {
                urls = urlClassLoader.getURLs();
            }
        }
        var projectResources = new ArrayList<ProjectResource>();
        for (URL url : urls) {
            try {
                try (var urlClassLoader1 = new URLClassLoader(new URL[]{url})) {
                    // Only the entry itself: its parent would find the resources of the application too
                    var resourceURL = urlClassLoader1.findResource(name);
                    if (resourceURL != null) {
                        projectResources.add(new ProjectResource(resourceURL));
                    }
                }
            } catch (IOException ignored) {
                // Failed to list resources, skip this project
            }
        }
        return projectResources.toArray(EMPTY_ARRAY);
    }
}
