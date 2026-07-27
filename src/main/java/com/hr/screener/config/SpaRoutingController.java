package com.hr.screener.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Vue Router uses HTML5 history mode. Direct navigation and browser refreshes
 * must therefore return the SPA entry point instead of being treated as static
 * resource lookups by Spring MVC.
 */
@Controller
public class SpaRoutingController {

    @GetMapping({
            "/login",
            "/dashboard",
            "/resumes",
            "/jobs",
            "/screening",
            "/results",
            "/recruitment",
            "/llm-config",
            "/mail-import"
    })
    public String forwardFrontendRoutes() {
        return "forward:/index.html";
    }
}
