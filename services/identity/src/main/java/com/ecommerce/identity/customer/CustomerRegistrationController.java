package com.ecommerce.identity.customer;

import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import com.ecommerce.identity.admin.application.exception.AdministratorException;

@Controller
@ConditionalOnProperty(prefix = "identity", name = "server-enabled", havingValue = "true")
record CustomerRegistrationController(StorefrontAuthorization authorization, CustomerRegistrationService registration) {
    private static final Set<String> FIELDS = Set.of("username", "displayName", "password", "_csrf");

    @GetMapping("/register")
    String form(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        if (!authorization.pending(request, response)) {
            response.setStatus(403);
            return null;
        }
        return "register";
    }

    @PostMapping(path = "/register", consumes = "application/x-www-form-urlencoded")
    String register(HttpServletRequest request, HttpServletResponse response, Model model) {
        if (form(request, response) == null) return null;
        var input = request.getParameterMap();
        if (request.getQueryString() != null
                || !FIELDS.containsAll(input.keySet())
                || input.values().stream().anyMatch(values -> values.length != 1)) {
            response.setStatus(400);
            return null;
        }
        try {
            String displayName = request.getParameter("displayName");
            registration.register(
                    request.getParameter("username"),
                    "".equals(displayName) ? null : displayName,
                    request.getParameter("password"));
            return "redirect:/login";
        } catch (AdministratorException invalid) {
            model.addAttribute("registrationError", true);
            response.setStatus(400);
            return "register";
        } catch (RejectedExecutionException busy) {
            response.setStatus(429);
            return null;
        }
    }
}
