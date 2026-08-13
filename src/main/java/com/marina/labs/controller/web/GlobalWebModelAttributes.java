package com.marina.labs.controller.web;

import com.marina.labs.service.BetaKeyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@ControllerAdvice(basePackages = "com.marina.labs.controller.web")
@RequiredArgsConstructor
public class GlobalWebModelAttributes {

    private final BetaKeyService betaKeyService;

    @ModelAttribute("baseUrl")
    public String baseUrl() {
        return ServletUriComponentsBuilder.fromCurrentRequest()
                .replacePath(null)
                .replaceQuery(null)
                .toUriString();
    }

    @ModelAttribute("betaEnabled")
    public boolean betaEnabled() {
        return betaKeyService.isBetaEnabled();
    }
}
