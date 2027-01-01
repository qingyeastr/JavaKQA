package com.qingyun.userportal.api.portal;

public record PortalSessionResponse(
        boolean authenticated,
        String username,
        String displayName) {
}
