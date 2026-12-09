package org.openl.rules.project.abstraction;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.openl.rules.common.ProjectException;
import org.openl.util.PropertiesUtils;

public class RulesProjectTags extends ProjectTags {

    public RulesProjectTags(AProject project) {
        super(project);
    }

    /**
     * Saves the tags of the project, which then has these tags only.
     *
     * <p>A project saved without tags has no tags file. The tags are copied, so the given map can change afterwards.
     */
    public synchronized void saveTags(Map<String, String> tags) throws ProjectException {
        if (tags.isEmpty()) {
            if (project.hasArtefact(TAGS_FILE_NAME)) {
                project.deleteArtefact(TAGS_FILE_NAME);
            }
        } else {
            var content = new ByteArrayOutputStream();
            try {
                PropertiesUtils.store(content, tags.entrySet());
            } catch (IOException e) {
                throw new ProjectException("Cannot save tags", e);
            }
            var stream = new ByteArrayInputStream(content.toByteArray());
            if (project.hasArtefact(TAGS_FILE_NAME)) {
                ((AProjectResource) project.getArtefact(TAGS_FILE_NAME)).setContent(stream);
            } else {
                project.addResource(TAGS_FILE_NAME, stream);
            }
        }
        this.tags.set(Collections.unmodifiableMap(new HashMap<>(tags)));
    }
}
