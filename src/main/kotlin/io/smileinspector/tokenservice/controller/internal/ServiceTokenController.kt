package io.smileinspector.tokenservice.controller.internal

import io.micronaut.context.annotation.Value
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Header
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Status
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.micronaut.security.annotation.Secured
import io.micronaut.security.rules.SecurityRule
import io.smileinspector.tokenservice.dto.IssueServiceTokenRequest
import io.smileinspector.tokenservice.dto.IssueUserTokenResponse
import io.smileinspector.tokenservice.exceptions.InvalidServiceSecretException
import io.smileinspector.tokenservice.service.TokenService
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

@Controller("/v1/tokens")
@Tag(name = "Tokens (Private API)")
@OpenAPIGroup("private")
open class ServiceTokenController(
    private val tokenService: TokenService,
    @Value("\${app.service-token-secret}") private val serviceTokenSecret: String,
) {
    @Secured(SecurityRule.IS_ANONYMOUS)
    @Post("/service")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    open suspend fun issueServiceToken(
        @Header("Authorization") authorization: String?,
        @Valid @Body request: IssueServiceTokenRequest
    ): IssueUserTokenResponse {
        verifySecret(authorization)
        val token = tokenService.issueTokenForService(
            accountUid = request.accountUid,
            userUid = request.userUid,
            permissions = request.permissions,
            ttlSeconds = request.ttlSeconds,
        )
        return IssueUserTokenResponse(token = token.token, expireAt = token.expireAt)
    }

    private fun verifySecret(authorization: String?) {
        val matches = serviceTokenSecret.isNotBlank() && !authorization.isNullOrBlank() && MessageDigest.isEqual(
            authorization.toByteArray(StandardCharsets.UTF_8),
            serviceTokenSecret.toByteArray(StandardCharsets.UTF_8),
        )
        if (!matches) throw InvalidServiceSecretException("Service token requested without the service secret")
    }
}
