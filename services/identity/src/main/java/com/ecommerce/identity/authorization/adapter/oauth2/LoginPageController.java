package com.ecommerce.identity.authorization.adapter.oauth2;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.ecommerce.identity.customer.StorefrontAuthorization;

@Controller
@ConditionalOnProperty(prefix = "identity", name = "server-enabled", havingValue = "true")
record LoginPageController(StorefrontAuthorization authorization) {
    @GetMapping("/login")
    String login(
            @RequestParam(name = "error", required = false) String error,
            @Value("${identity.backoffice-url}") String backofficeUrl,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        model.addAttribute("storefront", authorization.pending(request, response));
        model.addAttribute("loginError", error != null);
        var session = request.getSession(false);
        Object themeHint =
                session == null ? null : session.getAttribute(LoginLocaleFilter.THEME_HINT_SESSION_ATTRIBUTE);
        if (session != null) session.removeAttribute(LoginLocaleFilter.THEME_HINT_SESSION_ATTRIBUTE);
        String theme = LoginLocaleFilter.supportedTheme(themeHint instanceof String value ? value : null);
        model.addAttribute("loginThemeHint", theme == null ? "" : theme);
        model.addAttribute("loginTheme", theme == null ? "light" : theme);
        model.addAttribute("backofficeUrl", backofficeUrl);
        return "login";
    }
}
