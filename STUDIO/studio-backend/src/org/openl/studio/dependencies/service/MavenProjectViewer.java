package org.openl.studio.dependencies.service;

import static org.openl.rules.webstudio.dependencies.MavenDependencyResolver.namedMavenDependenciesOf;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.aether.artifact.Artifact;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.stereotype.Service;

import org.openl.rules.project.model.ProjectDependencyDescriptor;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.webstudio.dependencies.MavenDependencyResolver;
import org.openl.studio.dependencies.model.MavenProjectSummary;

/**
 * Lists the OpenL projects of the Maven repository the workspace of the client depends on.
 *
 * <p>A listed project is read, read-only, through the Projects API by the id
 * {@code maven:groupId:artifactId:version}.
 *
 * @author Yury Molchan
 */
@Service
public class MavenProjectViewer {

    /** The session of the client, which knows the projects of its workspace and the Maven repository. */
    @Lookup
    public WebStudio getWebStudio() {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    /**
     * The projects of the Maven repository the workspace depends on, as the projects of a repository are listed: every
     * one that a {@code rules.xml} of an opened project names by its coordinates, or by a name its {@code pom.xml}
     * gives the coordinates of, or that such a project names in turn, and that can be downloaded. A project of another
     * extension than {@code zip}, or with a classifier, is not listed: the coordinates of the list open the plain
     * archive.
     *
     * <p>Nothing is listed while no Maven repository is set.
     */
    public List<MavenProjectSummary> projects() {
        return dependencyClosure().projects();
    }

    /**
     * Whether the Maven coordinates name a project in the dependency closure of the user's workspace.
     *
     * <p>While no Maven repository is set, a directly named project remains recognizable so opening its link reports
     * the missing configuration. With a repository, a project enters the closure only after it is downloaded and its
     * name matches the dependency; transitive projects enter through such a project. A project already in the
     * workspace satisfies dependencies of its name without authorizing their Maven coordinates.
     */
    public boolean dependsOn(MavenCoordinates coordinates) {
        return dependencyClosure().coordinates().contains(coordinates);
    }

    private DependencyClosure dependencyClosure() {
        var studio = getWebStudio();
        var resolver = studio.getMavenDependencyResolver();
        if (resolver == null || !resolver.isEnabled()) {
            return new DependencyClosure(List.of(), directlyNamedCoordinates(studio));
        }
        var found = new LinkedHashMap<MavenCoordinates, MavenProjectSummary>();
        var coordinatesInClosure = new HashSet<MavenCoordinates>();
        var queue = new ArrayDeque<ProjectDependencyDescriptor>();
        var workspaceProjects = studio.getAllProjects();
        var workspaceNames = namesOf(workspaceProjects);
        // A downloaded project names by name the projects the pom.xml of the opened one depends on, as a compilation
        // finds them
        var pomProjects = new HashMap<String, String>();
        for (var project : workspaceProjects) {
            var ofPom = resolver.projectsOfPom(studio.pomOf(project)).coordinatesByName();
            ofPom.forEach(pomProjects::putIfAbsent);
            queue.addAll(mavenDependenciesOf(project, ofPom, workspaceNames));
        }
        var seen = new HashSet<String>();
        while (!queue.isEmpty()) {
            var dependency = queue.poll();
            var artifact = MavenDependencyResolver.artifactOf(dependency.getMavenArtifact());
            if (artifact != null && seen.add(dependency.getMavenArtifact())) {
                var coordinates = coordinatesOf(artifact);
                var project = resolver.projectOf(dependency).project();
                if (project != null) {
                    if (coordinates != null) {
                        coordinatesInClosure.add(coordinates);
                        found.putIfAbsent(coordinates,
                                new MavenProjectSummary(artifact.getGroupId(),
                                        artifact.getArtifactId(),
                                        artifact.getVersion(),
                                        project.getName()));
                    }
                    queue.addAll(mavenDependenciesOf(project, pomProjects, workspaceNames));
                }
            }
        }
        var projects = found.values()
                .stream()
                .sorted(Comparator.comparing(MavenProjectSummary::name)
                        .thenComparing(MavenProjectSummary::groupId)
                        .thenComparing(MavenProjectSummary::artifactId)
                        .thenComparing(MavenProjectSummary::version))
                .toList();
        return new DependencyClosure(projects, Set.copyOf(coordinatesInClosure));
    }

    /** The plain project coordinates written directly in the rules.xml files of the user's workspace. */
    private static Set<MavenCoordinates> directlyNamedCoordinates(WebStudio studio) {
        var found = new HashSet<MavenCoordinates>();
        var workspaceProjects = studio.getAllProjects();
        var workspaceNames = namesOf(workspaceProjects);
        for (var project : workspaceProjects) {
            for (var dependency : mavenDependenciesOf(project, Map.of(), workspaceNames)) {
                var coordinates = coordinatesOf(MavenDependencyResolver.artifactOf(dependency.getMavenArtifact()));
                if (coordinates != null) {
                    found.add(coordinates);
                }
            }
        }
        return Set.copyOf(found);
    }

    /** The Maven dependencies not satisfied by a project already in the user's workspace. */
    private static List<ProjectDependencyDescriptor> mavenDependenciesOf(ProjectDescriptor project,
                                                                         Map<String, String> pomProjects,
                                                                         Set<String> workspaceNames) {
        return namedMavenDependenciesOf(project.getDependencies(), pomProjects).stream()
                .filter(dependency -> !workspaceNames.contains(dependency.getName()))
                .toList();
    }

    private static Set<String> namesOf(List<ProjectDescriptor> projects) {
        var names = new HashSet<String>();
        projects.forEach(project -> names.add(project.getName()));
        return names;
    }

    /** The coordinates that open the artifact as a project, or {@code null} when no Maven project id represents it. */
    private static @Nullable MavenCoordinates coordinatesOf(@Nullable Artifact artifact) {
        return artifact == null || !isPlainArchive(artifact)
                ? null
                : new MavenCoordinates(artifact.getGroupId(), artifact.getArtifactId(), artifact.getVersion());
    }

    /**
     * Whether the artifact is a {@code zip} with no classifier: the project its coordinates open, which a project of
     * another extension or with a classifier is not.
     */
    private static boolean isPlainArchive(Artifact artifact) {
        return MavenDependencyResolver.ZIP.equals(artifact.getExtension()) && artifact.getClassifier().isEmpty();
    }

    /** The downloadable projects and every plain project coordinate authorized by the dependency walk. */
    private record DependencyClosure(List<MavenProjectSummary> projects, Set<MavenCoordinates> coordinates) {
    }
}
