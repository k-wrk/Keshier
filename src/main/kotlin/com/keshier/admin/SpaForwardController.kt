package com.keshier.admin

import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestHeader

/**
 * Redirects root requests to the Admin Dashboard (or returns a minimal JSON status for API clients)
 * and forwards SPA routes under /admin (excluding static assets with a file extension)
 * to /admin/index.html so Vue Router handles client-side navigation.
 */
@Controller
class SpaForwardController {

    @GetMapping("/")
    fun handleRoot(
        @RequestHeader(value = "Accept", required = false) accept: String?,
    ): Any {
        val wantsJson = accept != null &&
            accept.contains("application/json", ignoreCase = true) &&
            !accept.contains("text/html", ignoreCase = true)
        if (wantsJson) {
            return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(mapOf("service" to "keshier", "status" to "ok", "dashboard" to "/admin/"))
        }
        return "redirect:/admin/"
    }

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
