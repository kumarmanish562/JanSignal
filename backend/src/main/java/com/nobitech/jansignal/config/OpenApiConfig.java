package com.nobitech.jansignal.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME_NAME = "bearerAuth";

    @Bean
    public OpenAPI janSignalOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("JanSignal API")
                        .version("v1")
                        .description("Universal AI-powered public announcement and accessibility network. "
                                + "Every Voice. Every Language. Every Person. "
                                + "Protected operator endpoints require Authorization: Bearer <access-token> "
                                + "(production Cognito JWT validation is scheduled for Milestone 8)."))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME_NAME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("JWT bearer token for authenticated operator/verifier access.")))
                .tags(List.of(
                        new Tag().name("Announcement Management").description("Create, edit, retrieve and allocate versions"),
                        new Tag().name("Human Verification").description("Submit, verify and reject announcements"),
                        new Tag().name("Publication").description("Publish verified announcements"),
                        new Tag().name("Reconciliation").description("Review and resolve conflicts"),
                        new Tag().name("Supersession").description("Replace outdated authoritative information"),
                        new Tag().name("Withdrawal").description("Withdraw drafts and publications"),
                        new Tag().name("Version History").description("Retrieve historical announcements"),
                        new Tag().name("Verification Queue").description("Retrieve pending submissions"),
                        new Tag().name("Public Venue").description("Anonymous QR-based venue access"),
                        new Tag().name("Public Announcements").description("Anonymous authoritative feed")));
    }
}
