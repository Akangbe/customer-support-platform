package com.supportplatform.push;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;

/**
 * Which addresses we agree to post to. The address comes from the caller, so
 * without this a signed-in person could aim our server at anything it can reach.
 */
final class PushEndpointPolicy {

    private static final List<String> HOSTS = List.of("fcm.googleapis.com", "jmt17.google.com");
    private static final List<String> HOST_SUFFIXES = List.of(
            ".push.services.mozilla.com", ".push.apple.com", ".notify.windows.com");

    private PushEndpointPolicy() {
    }

    static boolean allows(String endpoint) {
        URI uri;
        try {
            uri = new URI(endpoint);
        } catch (URISyntaxException e) {
            return false;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)) {
            return false;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return HOSTS.contains(host) || HOST_SUFFIXES.stream().anyMatch(host::endsWith);
    }
}
