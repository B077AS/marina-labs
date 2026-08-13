package com.marina.labs.controller.web;

import com.marina.labs.security.CustomUserDetails;
import com.marina.labs.security.SecurityUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@RequiredArgsConstructor
public class DocsController {

    private final SecurityUtil securityUtil;

    @GetMapping("/docs")
    public String docs(Model model, @AuthenticationPrincipal CustomUserDetails principal) {
        boolean isAuthenticated = principal != null;

        model.addAttribute("isAuthenticated", isAuthenticated);
        if (isAuthenticated) {
            model.addAttribute("user", securityUtil.getCurrentUser(principal));
        }

        return "docs";
    }
}
