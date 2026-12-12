package org.openl.studio.repositories.service;

import java.io.IOException;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.RepositoryDelegate;

/**
 * Branch lookups shared by the services and validators that pick the branch a project is written to.
 *
 * @author Yury Molchan
 */
public final class BranchRepositories {

    private BranchRepositories() {
    }

    /**
     * Gives the repository the given one delegates to, without the access checks and other wrappers around it.
     */
    public static BranchRepository unwrap(BranchRepository repository) {
        Repository current = repository;
        while (current instanceof RepositoryDelegate delegate) {
            current = delegate.getOriginal();
        }
        return (BranchRepository) current;
    }

    /**
     * Gives the name of the existing branch that matches the given one, ignoring the case.
     *
     * <p>The given name is returned as it is when no branch matches it.
     */
    public static String canonicalBranchName(BranchRepository repository, String branch) throws IOException {
        return repository.listBranches()
                .stream()
                .filter(candidate -> candidate.equalsIgnoreCase(branch))
                .findFirst()
                .orElse(branch);
    }
}
