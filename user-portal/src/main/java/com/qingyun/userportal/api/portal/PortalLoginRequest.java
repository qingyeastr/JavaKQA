package com.qingyun.userportal.api.portal;

import jakarta.validation.constraints.NotBlank;

public record PortalLoginRequest(
        @NotBlank String username,
        @NotBlank String password) {
}
