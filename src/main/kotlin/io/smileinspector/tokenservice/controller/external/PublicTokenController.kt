package io.smileinspector.tokenservice.controller.external

import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.validation.Validated
import jakarta.validation.Valid
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Delete
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Status
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.micronaut.security.annotation.Secured
import io.micronaut.security.rules.SecurityRule
import io.smileinspector.tokenservice.annotation.PermissionsAllowed
import io.smileinspector.tokenservice.auth.Permission
import io.smileinspector.tokenservice.dto.CaseTokenClaimsResponse
import io.smileinspector.tokenservice.dto.CaseTokenResponse
import io.smileinspector.tokenservice.dto.CreateCaseTokenRequest
import io.smileinspector.tokenservice.dto.DeleteTokenRequest
import io.smileinspector.tokenservice.dto.IssueTokenRequest
import io.smileinspector.tokenservice.dto.IssueTokenResponse
import io.smileinspector.tokenservice.dto.IssueUserTokenRequest
import io.smileinspector.tokenservice.dto.IssueUserTokenResponse
import io.smileinspector.tokenservice.dto.PublicTokenItemListResponse
import io.smileinspector.tokenservice.service.TokenService
import io.smileinspector.tokenservice.service.UserSecurityContext
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID

@Controller("/v1/tokens")
@Tag(name = "Tokens (Public API)")
@OpenAPIGroup("public")
@Validated
open class PublicTokenController(
    private val tokenService: TokenService,
    private val userSecurityContext: UserSecurityContext,
) {
    @PermissionsAllowed(Permission.ACCOUNT_ADMIN)
    @Get("/by-account/current")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findForCurrentAccount(): PublicTokenItemListResponse {
        val accountUid = userSecurityContext.getAccountUid()
        return PublicTokenItemListResponse(tokenService.findByAccountUid(accountUid))
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN, Permission.CASES_READ)
    @Get("/by-creator/current")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findForCurrentUser(): PublicTokenItemListResponse {
        return PublicTokenItemListResponse(
            tokenService.findByCreatedByUid(userSecurityContext.getCurrentUserUid())
        )
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Get("/by-creator/{createdByUid}")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findByCreatedByUid(
        @PathVariable createdByUid: UUID
    ): PublicTokenItemListResponse {
        return PublicTokenItemListResponse(tokenService.findByCreatedByUid(createdByUid))
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN, Permission.CASES_WRITE)
    @Post("/cases/{code}")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    open suspend fun createCaseToken(@PathVariable code: String, @Body createCaseTokenRequest: CreateCaseTokenRequest?): CaseTokenResponse {
        val savedToken = tokenService.issueTokenForCase(code, createCaseTokenRequest)
        return CaseTokenResponse(savedToken.token, savedToken.tokenId ?: throw IllegalStateException("Token ID cannot be null for case token"))
    }

    @PermissionsAllowed(Permission.PATIENT_CASE_READ, Permission.CASES_READ)
    @Get("/cases/{code}")
    @Produces(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.OK)
    open suspend fun fetchCaseTokenClaims(@PathVariable code: String): CaseTokenClaimsResponse {
        return CaseTokenClaimsResponse.from(tokenService.fetchCaseTokenClaims())
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN, Permission.CASES_WRITE)
    @Get("/{tokenId}")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findByTokenId(@PathVariable tokenId: String): CaseTokenClaimsResponse {
        return CaseTokenClaimsResponse.from(tokenService.findByTokenId(tokenId))
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN, Permission.CASES_WRITE)
    @Delete
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.NO_CONTENT)
    open suspend fun deleteToken(@Body request: DeleteTokenRequest) {
        tokenService.deleteToken(request.token)
    }

    @Secured(SecurityRule.IS_ANONYMOUS)
    @Post("/issue")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    @Operation(
        summary = "Issue a short-lived public token for an API integration",
        description = "Authenticated by the api key itself, so no user sign-in is required. The account is taken " +
            "from the api key and the requested permissions are checked against what its API integration is " +
            "allowed to do; anything beyond that is rejected with 403. An empty permission list grants every " +
            "permission the integration has. `caseCode` and `filePaths` narrow the token to one case and, " +
            "optionally, to specific files of it; `filePaths` requires `caseCode`. `ttlSeconds` sets the lifetime of the token, from 1 second to 2 hours; " +
            "five minutes when omitted. Repeated calls with the same parameters reuse a still-valid token instead of issuing a new one.",
    )
    open suspend fun issueToken(@Valid @Body request: IssueTokenRequest): IssueTokenResponse {
        val token = tokenService.issueTokenForApiKey(
            apiKey = request.apiKey,
            requestedPermissions = request.permissions,
            caseCode = request.caseCode,
            filePaths = request.filePaths,
            ttlSeconds = request.ttlSeconds,
        )
        return IssueTokenResponse.from(token)
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Post("/users/{userUid}")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    open suspend fun issueUserToken(
        @PathVariable userUid: UUID,
        @Valid @Body request: IssueUserTokenRequest
    ): IssueUserTokenResponse {
        val token = tokenService.issueTokenForUser(userUid, request.apiKey)
        return IssueUserTokenResponse(
            token = token.token,
            expireAt = token.expireAt
        )
    }
}
