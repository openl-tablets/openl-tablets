package org.openl.studio.audit.service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Component;

import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.DesignTimeRepositoryListener;
import org.openl.rules.workspace.dtr.ProjectsChangedOutside;

/**
 * Records in the audit log the projects added to a design repository on the file system of the server or removed
 * from it outside OpenL Studio, such as by another program on disk, as a scan of the repository finds them.
 *
 * <p>One listener for the whole application, so each change is recorded once on a node, whatever the number of
 * sessions.
 *
 * <p>The events are recorded on a thread of their own, one after another: a scan may run within a request, and the
 * events belong neither to its transaction nor to its user. The events told before the application stops are
 * recorded before the audit log stops; those told after it are not recorded.
 */
@Slf4j
@Component
@DependsOn("auditService")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ProjectsChangedOutsideAuditor implements DesignTimeRepositoryListener {

    private final DesignTimeRepository designTimeRepository;
    private final ProjectAuditor projectAuditor;
    private final ExecutorService recorder;

    @Autowired
    public ProjectsChangedOutsideAuditor(DesignTimeRepository designTimeRepository, ProjectAuditor projectAuditor) {
        this(designTimeRepository,
                projectAuditor,
                Executors.newSingleThreadExecutor(Thread.ofVirtual().name("audit-projects-changed-outside").factory()));
    }

    @PostConstruct
    void register() {
        designTimeRepository.addListener(this);
    }

    @PreDestroy
    void unregister() {
        designTimeRepository.removeListener(this);
        recorder.close();
    }

    @Override
    public void onRepositoryModified() {
        // A re-read of the repository records nothing: only the projects it adds or removes are told
    }

    @Override
    public void onProjectsChangedOutside(ProjectsChangedOutside changes) {
        try {
            recorder.execute(() -> projectAuditor.changedOutside(changes));
        } catch (RejectedExecutionException e) {
            log.debug("The projects changed outside are not recorded: the application stops.", e);
        }
    }
}
