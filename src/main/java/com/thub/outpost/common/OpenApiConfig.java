package com.thub.outpost.common;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Describes the API in the generated OpenAPI document (/v3/api-docs) and Swagger UI.
 * springdoc builds the endpoint list from the controllers; this bean adds the general information.
 */
@Configuration
public class OpenApiConfig {

    static final String BEARER_SCHEME = "bearerAuth";

    /** Tag names, shared so controllers use @Tag(name = OpenApiConfig.GRANTS) and can't mistype them. */
    public static final String GRANTS = "Grants";
    public static final String ADMIN_GRANTS = "Admin – Grants";
    public static final String AUTH = "Auth";
    public static final String ME = "Me";
    public static final String CHALLENGES = "Challenges";
    public static final String MENTORS = "Mentors";
    public static final String LOOKUPS = "Lookups";
    public static final String ADMIN_LOOKUPS = "Admin – Lookups";
    public static final String ADMIN_PARTNERS = "Admin – Partners";
    public static final String ADMIN_OFFERS = "Admin – Offers";
    public static final String ADMIN_CHALLENGES = "Admin – Challenges";
    public static final String ADMIN_MENTORS = "Admin – Mentors";

    @Bean
    OpenAPI outpostOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Outpost API")
                        .version("v1")
                        .description("Outpost API: grants for startup founders. Onboard first via POST /api/v1/me/onboarding."))
                // Declares HOW to authenticate: an "Authorization: Bearer <JWT>" header.
                // This is what makes the "Authorize" button appear in Swagger UI (tokens arrive in OP-017).
                .components(new Components().addSecuritySchemes(BEARER_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                // Applies the scheme to every endpoint, so Swagger UI sends the token on all calls.
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME))
                // Declaring tags here controls their ORDER and DESCRIPTION in Swagger UI.
                // A controller joins a group with @Tag(name = "Grants") on the class.
                // Add one entry per feature as its controllers are built.
                .tags(List.of(
                        new Tag().name(GRANTS).description("Grants for founders"),
                        new Tag().name(ADMIN_GRANTS).description("Manage grants (admin)"),
                        new Tag().name(AUTH).description("Sign up and log in"),
                        new Tag().name(ME).description("Your account"),
                        new Tag().name(CHALLENGES).description("Corporate challenges for founders"),
                        new Tag().name(MENTORS).description("Mentors you can book a call with"),
                        new Tag().name(LOOKUPS).description("Stages and sectors"),
                        new Tag().name(ADMIN_LOOKUPS).description("Manage stages and sectors (admin)"),
                        new Tag().name(ADMIN_PARTNERS).description("Manage partners (admin)"),
                        new Tag().name(ADMIN_OFFERS).description("Manage offers (admin)"),
                        new Tag().name(ADMIN_CHALLENGES).description("Manage corporate challenges (admin)"),
                        new Tag().name(ADMIN_MENTORS).description("Manage mentors and approve applications (admin)")));
    }
}
