package com.qingyun.systemconfig.controller;

import com.qingyun.systemconfig.runtime.AssistantRuntimeConfigPayload;
import com.qingyun.systemconfig.runtime.RuntimeConfigExportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * intelligent-qa 拉取运行时配置的机器接口，鉴权由 InternalTokenFilter 完成。
 */
@RestController
@RequestMapping("/api/internal")
public class InternalAssistantRuntimeConfigController {

    private final RuntimeConfigExportService runtimeConfigExportService;

    public InternalAssistantRuntimeConfigController(RuntimeConfigExportService runtimeConfigExportService) {
        this.runtimeConfigExportService = runtimeConfigExportService;
    }

    @GetMapping("/assistant-runtime-config")
    public AssistantRuntimeConfigPayload assistantRuntimeConfig() {
        return runtimeConfigExportService.snapshot();
    }
}
