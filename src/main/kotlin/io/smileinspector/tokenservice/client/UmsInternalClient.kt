package io.smileinspector.tokenservice.client

import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpResponse
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Header
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.ResponseClosedException
import io.micronaut.retry.annotation.Retryable
import io.smileinspector.tokenservice.client.dto.PermissionsResponse
import java.util.UUID

/**
 * Separate from [UsersApiClient] on purpose: security.token.propagation is bound to the users-api and cases-api
 * service ids, and it would overwrite the api token below with the caller's own Authorization header.
 */
@Retryable(attempts = "3", delay = "100ms", includes = [ResponseClosedException::class])
@Client(id = "ums-internal")
interface UmsInternalClient {
    @Get("/v1/service-users/by-account/{accountUid}")
    suspend fun fetchServiceUser(
        @PathVariable accountUid: UUID,
        @Header(HttpHeaders.AUTHORIZATION) bearer: String,
    ): HttpResponse<PermissionsResponse>
}
