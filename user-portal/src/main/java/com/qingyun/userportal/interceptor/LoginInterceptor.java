package com.qingyun.userportal.interceptor;

import com.qingyun.userportal.web.PortalSessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class LoginInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(PortalSessionConstants.PORTAL_USER) != null) {
            return true;
        }
        response.sendRedirect("/ui/login");
        return false;
    }
}
