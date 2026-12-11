package io.smileinspector.tokenservice.service

import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import java.util.UUID

@Singleton
open class ApiIntegrationsService(
    private val usersService: UsersService,
    private val apiKeysService: ApiKeysService,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    open suspend fun createIntegration(name: String?, expireAt: Long?, accountUid: UUID? = null): ApiKeyItem {
        val integration = usersService.createApiIntegration(accountUid)
        val apiKey = apiKeysService.create(expireAt, integration.accountUid, name)

        logger.info(
            "Issued api key {} for the service user {} of account {}",
            apiKey.apiKeyId,
            integration.userUid,
            integration.accountUid,
        )

        return apiKey
    }
}
