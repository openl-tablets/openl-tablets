package org.openl.rules.ruleservice.servlet;

import java.util.Collection;
import java.util.jar.Manifest;

public interface ServiceInfoProvider {

    /**
     * Returns a list of errors for the unsuccessfully deployed service.
     */
    Collection<String> getServiceErrors(String deployPath);

    /**
     * Returns MANIFEST.MF description for the given service.
     */
    Manifest getManifest(String deployPath);

    /**
     * Returns a list of deployed services.
     */
    Collection<ServiceInfo> getServicesInfo();

    /**
     * Checks if service info provider is ready (there are no connection issues etc.).
     */
    boolean isReady();

    /**
     * Tells whether the services found at the start of the application are still being deployed.
     *
     * <p>It is so only when the services are deployed in the background; otherwise the application is not up
     * before they are deployed.
     */
    default boolean isStarting() {
        return false;
    }
}
