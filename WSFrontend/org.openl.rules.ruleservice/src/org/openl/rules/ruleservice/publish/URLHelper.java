package org.openl.rules.ruleservice.publish;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;


@Slf4j
public final class URLHelper {

    private URLHelper() {
    }

    /**
     * Returns the address of a service for the given URL. The address has no leading slash, its path segments are
     * encoded, and {@code .} and {@code ..} segments are resolved.
     *
     * @throws IllegalArgumentException if the URL has nothing but slashes
     */
    public static String processURL(String url) {
        var ret = StringUtils.stripStart(url, "/");
        if (ret.isEmpty()) {
            throw new IllegalArgumentException(
                    "Service URL '%s' has no path. Set a URL such as 'my-service' in rules-deploy.xml.".formatted(url));
        }
        var parts = ret.split("/", -1);
        var encoded = Arrays.stream(parts)
                .map(part -> URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(Collectors.joining("/"));
        try {
            var uri = new URI(encoded);
            uri = uri.normalize();
            return uri.toString();
        } catch (URISyntaxException e) {
            log.error("URL processing has been failed.", e);
            return url;
        }
    }
}
