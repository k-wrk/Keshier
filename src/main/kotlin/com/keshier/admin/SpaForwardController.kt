package com.keshier.admin

import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping

/**
 * Forwards SPA routes under /admin (excluding static assets with a file extension)
 * to /admin/index.html so Vue Router handles client-side navigation.
 */
@Controller
class SpaForwardController {

    @GetMapping("/admin")
    fun redirectAdminRoot(): String = "redirect:/admin/"

    @GetMapping(
        "/admin/",
        "/admin/{path:[^.]*}",
        "/admin/{path:[^.]*}/{subpath:[^.]*}",
        "/admin/{path:[^.]*}/{subpath:[^.]*}/{leaf:[^.]*}",
    )
    fun forwardAdminSpa(): String = "forward:/admin/index.html"
}
