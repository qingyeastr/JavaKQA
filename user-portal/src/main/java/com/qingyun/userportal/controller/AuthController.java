package com.qingyun.userportal.controller;

import com.qingyun.userportal.service.PortalAuthService;
import com.qingyun.userportal.web.PortalLoginForm;
import com.qingyun.userportal.web.PortalSessionConstants;
import com.qingyun.userportal.web.PortalUserSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class AuthController {

    private final PortalAuthService portalAuthService;

    public AuthController(PortalAuthService portalAuthService) {
        this.portalAuthService = portalAuthService;
    }

    @GetMapping("/login")
    public String loginPage(HttpServletRequest request, Model model) {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(PortalSessionConstants.PORTAL_USER) != null) {
            return "redirect:/";
        }
        if (!model.containsAttribute("portalLoginForm")) {
            model.addAttribute("portalLoginForm", new PortalLoginForm());
        }
        return "login";
    }

    @PostMapping("/login")
    public String login(@Valid @ModelAttribute("portalLoginForm") PortalLoginForm portalLoginForm,
            BindingResult bindingResult,
            HttpSession session,
            HttpServletRequest servletRequest,
            Model model) {
        if (bindingResult.hasErrors()) {
            return "login";
        }

        Optional<PortalUserSession> portalUser = portalAuthService.authenticate(
                portalLoginForm.getUsername(), portalLoginForm.getPassword());
        if (portalUser.isEmpty()) {
            model.addAttribute("errorMessage", "登录失败，请检查用户名和密码后重新输入");
            return "login";
        }

        servletRequest.changeSessionId();
        session.setAttribute(PortalSessionConstants.PORTAL_USER, portalUser.get());
        return "redirect:/";
    }

    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }
}
