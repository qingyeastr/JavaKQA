package com.qingyun.userportal.controller;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Vue SPA 的 HTML 入口：实际静态文件由 Vite 构建到 static/ui，历史路由在这里回退到 index.html。
 */
@Controller
public class UserPortalUiController {

    private static final Resource INDEX_HTML = new ClassPathResource("static/ui/index.html");

    @GetMapping("/ui")
    public String uiRoot() {
        return "redirect:/ui/qa";
    }

    @GetMapping({"/ui/", "/ui/login", "/ui/qa"})
    public ResponseEntity<Resource> uiIndex() {
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_HTML)
                .body(INDEX_HTML);
    }
}
