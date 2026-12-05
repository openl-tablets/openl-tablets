package org.openl.rules.ruleservice.publish;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;


@Slf4j
public final class URLHelper {

    private URLHelper() {
    }

    public static String processURL(String url) {
        var ret = url;
        while (ret.charAt(0) == '/') {
            ret = ret.substring(1);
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
