package com.marina.labs.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class ApiDocConfig {

    private static final String API_KEY_SCHEME = "ServiceApiKey";

    @Bean
    public OpenAPI serviceApiOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Marina Labs Service API")
                        .version("1.0.0")
                        .description("""
                                Validate Singapore PEPPOL / InvoiceNow documents and generate invoice PDFs \
                                directly from your own systems, the same validation engine that powers the \
                                Marina Labs dashboard, exposed as a small set of synchronous HTTP endpoints.

                                ## Authentication
                                Every request must carry a **service key** in the `X-API-Key` header:

                                ```
                                X-API-Key: ml_svc_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
                                ```

                                Service keys are created from **Dashboard → API Keys** and shown in full only \
                                once, at creation time. Store the value securely and revoke it immediately if \
                                it is ever exposed. Requests with a missing or invalid key are rejected with \
                                `401 Unauthorized` before any business logic runs.

                                Click **Authorize** above to attach a key to every request you try out on this page.

                                ## Getting started
                                1. Sign in to the dashboard and open **API Keys**.
                                2. Create a **Service Key** and copy it immediately: it cannot be retrieved again.
                                3. Send it as `X-API-Key` on any endpoint below.

                                ## Usage limits
                                Each account has a flat monthly allowance, metered separately for validations \
                                and PDF conversions. Once exhausted, affected endpoints return \
                                `429 Too Many Requests` until counters reset at 03:00 server time on the \
                                1st of the month.
                                """))
                .tags(List.of(
                        new Tag()
                                .name("Invoice Validation")
                                .description("Validate individual or batched PEPPOL / InvoiceNow XML documents against schema, UBL structure, PEPPOL, and Singapore PINT-SG / IRAS InvoiceNow rules."),
                        new Tag()
                                .name("PDF Generation")
                                .description("Render a validated invoice document as a formatted, human-readable PDF.")
                ))
                .components(new Components()
                        .addSecuritySchemes(API_KEY_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-API-Key")
                                .description("Service key issued from Dashboard → API Keys, prefixed with `ml_svc_`.")))
                .addSecurityItem(new SecurityRequirement().addList(API_KEY_SCHEME));
    }
}
