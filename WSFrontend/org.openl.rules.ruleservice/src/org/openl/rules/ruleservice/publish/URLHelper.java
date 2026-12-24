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

    /** The first path segment of the administration API, which no service may take. */
    private static final String ADMIN_ROOT = "admin";

    private URLHelper() {
    }

    /**
     * Returns the address of a service for the given URL. The address has no leading slash, its path segments are
     * encoded, and {@code .} and {@code ..} segments are resolved.
     *
     * <p>
     * An address under {@code admin/} is refused: it belongs to the administration of the application. So is an
     * address that leaves the application, such as {@code ../other}.
     *
     * @throws IllegalArgumentException if the URL has nothing but slashes, leads under {@code admin/} or leads out of
     *                                  the application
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
            return validated(url, uri.normalize().toString());
        } catch (URISyntaxException e) {
            log.error("URL processing has been failed.", e);
            return url;
        }
    }

    private static String validated(String url, String address) {
        var slash = address.indexOf('/');
        var root = slash < 0 ? address : address.substring(0, slash);
        if (root.isEmpty() || root.equals("..")) {
            throw new IllegalArgumentException(
                    "Service URL '%s' leads out of the application. Set a URL such as 'my-service' in rules-deploy.xml."
                            .formatted(url));
        }
        if (root.equals(ADMIN_ROOT)) {
            throw new IllegalArgumentException(
                    ("Service URL '%s' leads to '%s', which is reserved for the administration. "
                            + "Set another URL in rules-deploy.xml.").formatted(url, address));
        }
        return address;
    }
}
