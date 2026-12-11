package io.smileinspector.tokenservice.service

import io.micronaut.context.annotation.Value
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.retry.annotation.Retryable
import io.smileinspector.tokenservice.client.UmsInternalClient
import io.smileinspector.tokenservice.client.UsersApiClient
import io.smileinspector.tokenservice.client.dto.ApiIntegrationDto
import io.smileinspector.tokenservice.client.dto.CreateApiIntegrationRequest
import io.smileinspector.tokenservice.client.dto.UserDto
import io.smileinspector.tokenservice.client.dto.UserInfo
import io.smileinspector.tokenservice.exceptions.RetryableExternalServiceException
import jakarta.inject.Singleton
import java.util.UUID

@Singleton
@Retryable(
    attempts = "3",
    delay = "100ms",
    includes = [RetryableExternalServiceException::class]
)
class UsersService(
    val usersApiClient: UsersApiClient,
    val umsInternalClient: UmsInternalClient,
    @Value("\${ums.api-token}") val umsApiToken: String,
) {
    suspend fun getCurrentUserInfo(bearerToken: String): UserInfo = withRetryableNetworkErrors {
        usersApiClient.fetchCurrentUserPermissions(bearerToken).getBodyOrThrow()
    }

    suspend fun getUserInfo(userUid: UUID): UserInfo = withRetryableNetworkErrors {
        usersApiClient.fetchUserPermissions(userUid).getBodyOrThrow()
    }

    suspend fun getUserByUid(uid: UUID): UserDto = withRetryableNetworkErrors {
        usersApiClient.getUserByUid(uid).getBodyOrThrow()
    }

    suspend fun createApiIntegration(accountUid: UUID? = null): ApiIntegrationDto = withRetryableNetworkErrors {
        val request = CreateApiIntegrationRequest()
        val response = if (accountUid == null) {
            usersApiClient.createApiIntegration(request)
        } else {
            usersApiClient.createApiIntegrationForAccount(accountUid, request)
        }
        response.getBodyOrThrow(setOf(HttpStatus.OK, HttpStatus.CREATED))
    }

    suspend fun findServiceUser(accountUid: UUID): UserInfo? = withRetryableNetworkErrors {
        try {
            umsInternalClient.fetchServiceUser(accountUid, "Bearer $umsApiToken").getBodyOrThrow()
        } catch (e: HttpClientResponseException) {
            if (e.status == HttpStatus.NOT_FOUND) null else throw e
        }
    }
}
