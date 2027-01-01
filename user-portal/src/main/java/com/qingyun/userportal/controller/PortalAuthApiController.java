package com.qingyun.userportal.controller;

import com.qingyun.userportal.api.portal.PortalLoginRequest;
import com.qingyun.userportal.api.portal.PortalSessionResponse;
import com.qingyun.userportal.service.PortalAuthService;
import com.qingyun.userportal.web.PortalSessionConstants;
import com.qingyun.userportal.web.PortalUserSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portal")
public class PortalAuthApiController {

    private final PortalAuthService portalAuthService;

    public PortalAuthApiController(PortalAuthService portalAuthService) {
        this.portalAuthService = portalAuthService;
    }

    @GetMapping("/session")
    public PortalSessionResponse session(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object value = session == null ? null : session.getAttribute(PortalSessionConstants.PORTAL_USER);
        if (value instanceof PortalUserSession portalUser) {
            return new PortalSessionResponse(true, portalUser.username(), portalUser.displayName());
        }
        return new PortalSessionResponse(false, null, null);
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody PortalLoginRequest request, HttpServletRequest servletRequest) {
        Optional<PortalUserSession> portalUser = portalAuthService.authenticate(
                request.username(), request.password());
        if (portalUser.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "用户名或密码不正确"));
        }
        HttpSession session = servletRequest.getSession(true);
        servletRequest.changeSessionId();
        session.setAttribute(PortalSessionConstants.PORTAL_USER, portalUser.get());
        return ResponseEntity.ok(new PortalSessionResponse(
                true, portalUser.get().username(), portalUser.get().displayName()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ResponseEntity.noContent().build();
    }
}
