package org.openl.studio.repositories.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import org.openl.rules.repository.IgnoredPaths;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.webstudio.web.repository.cache.ProjectVersionCacheManager;
import org.openl.rules.webstudio.web.repository.cache.ProjectVersionCacheMonitor;
import org.openl.rules.webstudio.web.repository.cache.ProjectVersionH2CacheDB;
import org.openl.rules.workspace.dtr.DesignTimeRepository;

/**
 * The cache that finds the design revision of a deployed project, and the monitor that indexes the design
 * repositories for it.
 */
@Configuration
public class ProjectVersionCacheConfiguration {

    /**
     * The ignored paths and the protected files decide which revisions the cache holds, so a change of these settings
     * builds it anew.
     */
    @Bean
    public ProjectVersionH2CacheDB projectVersionCacheDB(
            @Value("${openl.home}") String openLHome,
            @Value("${" + IgnoredPaths.PROPERTY + ":}") String ignoredPaths,
            @Value("${" + ProjectFiles.PROTECTED_PROPERTY + ":}") String protectedFiles) {
        var cache = new ProjectVersionH2CacheDB();
        cache.setOpenLHome(openLHome);
        cache.setSettings(ignoredPaths, protectedFiles);
        return cache;
    }

    @Bean
    public ProjectVersionCacheManager projectVersionCacheManager(
            ProjectVersionH2CacheDB projectVersionCacheDB,
            DesignTimeRepository designTimeRepository,
            ProjectFiles projectFiles,
            @Value("${repository.cache.monitor.enabled}") boolean enabled) {
        var manager = new ProjectVersionCacheManager();
        manager.setProjectVersionCacheDB(projectVersionCacheDB);
        manager.setDesignRepository(designTimeRepository);
        manager.setProjectFiles(projectFiles);
        manager.setEnabled(enabled);
        return manager;
    }

    @Bean(destroyMethod = "release")
    public ProjectVersionCacheMonitor projectVersionCacheMonitor(
            ProjectVersionH2CacheDB projectVersionCacheDB,
            ProjectVersionCacheManager projectVersionCacheManager,
            DesignTimeRepository designTimeRepository,
            @Value("${repository.cache.monitor.enabled}") boolean enabled) {
        var monitor = new ProjectVersionCacheMonitor(new SimpleGrantedAuthority("ADMIN"));
        monitor.setProjectVersionCacheDB(projectVersionCacheDB);
        monitor.setProjectVersionCacheManager(projectVersionCacheManager);
        monitor.setDesignRepository(designTimeRepository);
        monitor.setEnabled(enabled);
        return monitor;
    }
}
