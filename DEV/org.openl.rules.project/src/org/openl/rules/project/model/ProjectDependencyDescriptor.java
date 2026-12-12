package org.openl.rules.project.model;

import static org.openl.rules.project.model.ProjectDependencyDescriptor.DEPENDENCY_TAG;

import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;

import lombok.Getter;
import lombok.Setter;

import org.openl.util.StringUtils;

@XmlRootElement(name = DEPENDENCY_TAG)
@XmlAccessorType(XmlAccessType.FIELD)
@Getter
@Setter
public class ProjectDependencyDescriptor {
    static final String DEPENDENCY_TAG = "dependency";
    /** The name of the project depended on, its spaces collapsed as the name of a project is. */
    @XmlJavaTypeAdapter(CollapsedStringAdapter2.class)
    private String name;
    private Boolean autoIncluded;
    @XmlJavaTypeAdapter(CollapsedStringAdapter2.class)
    private String mavenArtifact;

    public boolean isAutoIncluded() {
        return Boolean.TRUE.equals(autoIncluded);
    }

    public void setAutoIncluded(boolean value) {
        autoIncluded = value ? Boolean.TRUE : null;
    }

    @SuppressWarnings("unused")
    private void beforeMarshal(Marshaller marshaller) {
        name = StringUtils.trimToNull(name);
        mavenArtifact = StringUtils.trimToNull(mavenArtifact);
    }
}
