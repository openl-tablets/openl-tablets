package org.openl.rules.project.abstraction;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.openl.rules.common.ProjectException;
import org.openl.util.PropertiesUtils;

@RequiredArgsConstructor
@Slf4j
public class ProjectTags {
    public static final String TAGS_FILE_NAME = "tags.properties";
    protected final AProject project;
    protected final AtomicReference<Map<String, String>> tags = new AtomicReference<>();

    private Map<String, String> readTagsFromStream(InputStream projectTagsFileStream) {
        var readTags = new HashMap<String, String>();
        try {
            PropertiesUtils.load(projectTagsFileStream, readTags::put);
        } catch (IOException e) {
            log.error(e.getMessage(), e);
        }
        return readTags;
    }

    public Map<String, String> getTags() {
        var readTags = tags.get();
        if (readTags == null) {
            synchronized (this) {
                readTags = tags.get();
                if (readTags == null) {
                    readTags = readTags();
                    tags.set(readTags);
                }
            }
        }
        return readTags;
    }

    /**
     * Reads the tags of the project from its tags file.
     *
     * <p>A project without the file has no tags. So has a project whose file is deleted by another program while it
     * is read, such as a project folder deleted on disk.
     */
    private Map<String, String> readTags() {
        if (project.hasArtefact(TAGS_FILE_NAME)) {
            try {
                var artefact = project.getArtefact(TAGS_FILE_NAME);
                if (artefact instanceof AProjectResource resource) {
                    try (var projectTagsFileStream = resource.getContent()) {
                        return readTagsFromStream(projectTagsFileStream);
                    }
                }
            } catch (ProjectException | IOException e) {
                logFailure(e);
                return Map.of();
            }
        }
        return Map.of();
    }

    private static void logFailure(Exception e) {
        // A file the repository does not hold any more, see AProjectResource.getContent
        if (e.getCause() instanceof FileNotFoundException) {
            log.debug("The tags file is deleted before it is read: {}", e.getMessage());
        } else {
            log.error(e.getMessage(), e);
        }
    }
}
