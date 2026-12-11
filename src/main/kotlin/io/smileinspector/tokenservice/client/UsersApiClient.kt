package io.smileinspector.tokenservice.client

import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpResponse
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Header
import io.micronaut.http.annotation.Post
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.ResponseClosedException
import io.micronaut.retry.annotation.Retryable
import io.smileinspector.tokenservice.client.dto.ApiIntegrationDto
import io.smileinspector.tokenservice.client.dto.CreateApiIntegrationRequest
import io.smileinspector.tokenservice.client.dto.PermissionsResponse
import io.smileinspector.tokenservice.client.dto.RegionRestrictedAccountsDto
import io.smileinspector.tokenservice.client.dto.UserDto
import java.util.UUID

@Retryable(attempts = "3", delay = "100ms", includes = [ResponseClosedException::class])
@Client(id = "users-api")
interface UsersApiClient {
    @Get(value = "/v1/users/current/permissions")
    suspend fun fetchCurrentUserPermissions(
        @Header(HttpHeaders.AUTHORIZATION) bearer: String
    ): HttpResponse<PermissionsResponse>

    @Get(value = "/v1/users/{userUid}/permissions")
    suspend fun fetchUserPermissions(userUid: UUID): HttpResponse<PermissionsResponse>

    @Post(value = "/v1/accounts/current/api-integrations")
    suspend fun createApiIntegration(
        @Body request: CreateApiIntegrationRequest
    ): HttpResponse<ApiIntegrationDto>

    @Post(value = "/v1/accounts/{accountUid}/api-integrations")
    suspend fun createApiIntegrationForAccount(
        accountUid: UUID,
        @Body request: CreateApiIntegrationRequest
    ): HttpResponse<ApiIntegrationDto>

    @Get(value = "/v1/users/{uid}")
    suspend fun getUserByUid(
        uid: UUID
    ): HttpResponse<UserDto>

    @Get(value = "/v1/accounts/region-restricted")
    suspend fun getRegionRestrictedAccounts(): HttpResponse<RegionRestrictedAccountsDto>
}
