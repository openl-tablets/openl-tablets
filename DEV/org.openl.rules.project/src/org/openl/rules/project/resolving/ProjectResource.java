package org.openl.rules.project.resolving;

import java.io.File;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import lombok.Getter;

public final class ProjectResource {
    @Getter
    private final URL url;

    ProjectResource(URL url) {
        this.url = Objects.requireNonNull(url, "url cannot be null");
    }

    public String getFile() {
        return new File(URLDecoder.decode(url.getFile(), StandardCharsets.UTF_8)).getPath();
    }
}
