package io.smileinspector.tokenservice.config

import io.micronaut.openapi.annotation.OpenAPIGroupInfo
import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.security.SecurityScheme
import io.swagger.v3.oas.annotations.tags.Tag

@OpenAPIDefinition(
    info = Info(
        title = "Token Management API",
        version = "1.0.0",
        description = "The Token Management API provides endpoints for creating, retrieving, and deleting API keys and tokens in SmileInspector. It supports account-level API access, case-specific public tokens, and user token issuance for integrations that need controlled and traceable authentication flows."
    ),
    security = [SecurityRequirement(name = "BearerAuth")],
)
@SecurityScheme(
    name = "BearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT",
    `in` = SecuritySchemeIn.HEADER,
)
@OpenAPIGroupInfo(
    names = ["public"],
    info = OpenAPIDefinition(
        info = Info(
            title = "Token Management API",
            version = "1.0.0",
            description = "The Token Management API provides endpoints for creating, retrieving, and deleting API keys and tokens in SmileInspector. It supports account-level API access, case-specific public tokens, and user token issuance for integrations that need controlled and traceable authentication flows.",
        ),
        security = [SecurityRequirement(name = "BearerAuth")],
    ),
)
@OpenAPIGroupInfo(
    names = ["private"],
    info = OpenAPIDefinition(
        info = Info(
            title = "Token Management API (Private)",
            version = "1.0.0",
            description = "The Token Management API provides endpoints for creating, retrieving, and deleting API keys and tokens in SmileInspector. It supports account-level API access, case-specific public tokens, and user token issuance for integrations that need controlled and traceable authentication flows.",
        ),
        security = [SecurityRequirement(name = "BearerAuth")],
        tags = [],
    ),
)
class OpenApiDefinition
