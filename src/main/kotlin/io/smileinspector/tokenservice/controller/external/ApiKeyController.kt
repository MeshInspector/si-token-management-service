package io.smileinspector.tokenservice.controller.external

import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Delete
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Status
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.tokenservice.annotation.PermissionsAllowed
import io.smileinspector.tokenservice.auth.Permission
import io.smileinspector.tokenservice.dto.ApiKeyRequest
import io.smileinspector.tokenservice.dto.ApiKeyResponse
import io.smileinspector.tokenservice.dto.ApiKeySummaryListResponse
import io.smileinspector.tokenservice.dto.ApiKeySummaryResponse
import io.smileinspector.tokenservice.dto.CreateApiKeyRequest
import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import io.smileinspector.tokenservice.service.ApiIntegrationsService
import io.smileinspector.tokenservice.service.ApiKeysService
import io.smileinspector.tokenservice.service.UserSecurityContext
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID

@Controller("/v1/api-keys")
@Tag(name = "API Keys (Public API)")
@OpenAPIGroup("public")
open class ApiKeyController(
    private val apiKeysService: ApiKeysService,
    private val apiIntegrationsService: ApiIntegrationsService,
    private val userSecurityContext: UserSecurityContext
) {

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Post
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    @Operation(
        summary = "Issue an api key for the current account",
        description = "The first call also sets up the account's API integration. The key value is returned here " +
            "and by GET /v1/api-keys/by-id/{apiKeyId}; it is never included in the key listings.",
    )
    open suspend fun create(@Body request: CreateApiKeyRequest?): ApiKeyResponse {
        return ApiKeyResponse.from(apiIntegrationsService.createIntegration(request?.name, request?.expireAt))
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN)
    @Post("/by-account/{accountUid}")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    @Operation(summary = "Issue an api key for another account, root admin only")
    open suspend fun createForAccount(
        @PathVariable accountUid: UUID,
        @Body request: CreateApiKeyRequest?
    ): ApiKeyResponse {
        return ApiKeyResponse.from(
            apiIntegrationsService.createIntegration(request?.name, request?.expireAt, accountUid)
        )
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Get("/by-id/{apiKeyId}")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Reveal the value of a single api key")
    open suspend fun findByApiKeyId(@PathVariable apiKeyId: String): ApiKeyResponse {
        return ApiKeyResponse.from(apiKeysService.findByApiKeyId(apiKeyId))
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Get("/by-account/current")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findForCurrentAccount(): ApiKeySummaryListResponse {
        return apiKeysService.findForCurrentAccount().toSummaryListResponse()
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN)
    @Get("/by-account/{accountUid}")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findByAccountUid(@PathVariable accountUid: UUID): ApiKeySummaryListResponse {
        return apiKeysService.findByAccountUid(accountUid).toSummaryListResponse()
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Get("/by-creator/current")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findForCurrentUser(): ApiKeySummaryListResponse {
        return apiKeysService.findByCreatedByUid(userSecurityContext.getCurrentUserUid()).toSummaryListResponse()
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Get("/by-creator/{createdByUid}")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findByCreatedByUid(@PathVariable createdByUid: UUID): ApiKeySummaryListResponse {
        return apiKeysService.findByCreatedByUid(createdByUid).toSummaryListResponse()
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Delete("/by-id/{apiKeyId}")
    @Consumes(MediaType.ALL) // The request carries no body, so callers may send any (or no) content type
    @Status(HttpStatus.NO_CONTENT)
    @Operation(
        summary = "Revoke an api key by its id",
        description = "Tokens already issued for the key stay valid until they expire.",
    )
    open suspend fun deleteByApiKeyId(@PathVariable apiKeyId: String) {
        apiKeysService.deleteByApiKeyId(apiKeyId)
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Delete
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.NO_CONTENT)
    open suspend fun delete(@Body request: ApiKeyRequest) {
        apiKeysService.delete(request.apiKey)
    }
}

private fun List<ApiKeyItem>.toSummaryListResponse() =
    ApiKeySummaryListResponse(map { ApiKeySummaryResponse.from(it) })
