package io.smileinspector.tokenservice.controller.internal

import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Put
import io.micronaut.http.annotation.Status
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.tokenservice.annotation.PermissionsAllowed
import io.smileinspector.tokenservice.auth.Permission
import io.smileinspector.tokenservice.dto.MoveCaseTokensToRegionRequest
import io.smileinspector.tokenservice.dto.PublicTokenItemListResponse
import io.smileinspector.tokenservice.service.TokenService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID

@Controller("/v1/tokens")
@Tag(name = "Tokens (Private API)")
@OpenAPIGroup("private")
open class PublicTokenController(
    private val tokenService: TokenService
) {
    @PermissionsAllowed(Permission.ROOT_ADMIN)
    @Get("/by-account/{accountUid}")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun findByAccountUid(@PathVariable accountUid: UUID): PublicTokenItemListResponse {
        return PublicTokenItemListResponse(tokenService.findByAccountUid(accountUid))
    }

    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN)
    @Put("/cases/{code}/region")
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.NO_CONTENT)
    @Operation(
        summary = "Point case tokens at another storage region",
        description = "Called by CMS after it has copied the patient viewer files of these tokens to the new region. " +
            "Every token sharing one of the given tokenIds must belong to the case. Unknown or expired tokenIds are skipped.",
    )
    open suspend fun moveCaseTokensToRegion(
        @PathVariable code: String,
        @Body request: MoveCaseTokensToRegionRequest,
    ) {
        tokenService.moveCaseTokensToRegion(code, request)
    }
}
