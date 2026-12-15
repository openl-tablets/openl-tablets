package org.openl.rules.webstudio.web.repository;

import java.util.Objects;

import lombok.RequiredArgsConstructor;

import org.openl.rules.repository.api.Repository;
import org.openl.security.acl.repository.SecuredRepositoryFactory;
import org.openl.security.acl.repository.SimpleRepositoryAclService;

@RequiredArgsConstructor
public class SecuredRepositoryFactoryProxy implements RepositoryFactoryProxy {

    private final DefaultRepositoryFactoryProxy delegate;
    private final SimpleRepositoryAclService simpleRepositoryAclService;

    @Override
    public String getRepoListConfig() {
        return delegate.getRepoListConfig();
    }

    @Override
    public Repository getRepositoryInstance(String configName) {
        // The delegate opens the repository or fails: it never answers with none
        var repository = Objects.requireNonNull(delegate.getRepositoryInstance(configName), configName);
        return SecuredRepositoryFactory.wrapToSecureRepo(repository, simpleRepositoryAclService);
    }

    @Override
    public void destroy() {
        delegate.destroy();
    }

    @Override
    public String getBasePath(String configName) {
        return delegate.getBasePath(configName);
    }
}
