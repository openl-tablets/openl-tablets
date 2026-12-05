package org.openl.rules.project.abstraction;

import org.openl.rules.common.ProjectException;
import org.openl.rules.common.impl.ArtefactPathImpl;

public interface IProjectFolder extends IProjectArtefact {

    String getFolderPath();

    IProjectArtefact getArtefact(String name) throws ProjectException;

    ArtefactPathImpl getArtefactPath();

}
