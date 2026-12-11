package io.smileinspector.tokenservice.service

import io.smileinspector.tokenservice.exceptions.ApiKeyLimitExceededException
import io.smileinspector.tokenservice.exceptions.ObjectNotFoundException
import io.smileinspector.tokenservice.repository.ApiKeyStorage
import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import java.util.UUID

const val MAX_API_KEYS_PER_ACCOUNT = 3

@Singleton
open class ApiKeysService(
    private val userSecurityContext: UserSecurityContext,
    private val apiKeyStorage: ApiKeyStorage,
    private val accessControlService: AccessControlService
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    fun generateApiKeyString(): String {
        val uuid = UUID.randomUUID().toString().replace("-", "").uppercase()
        return "key-$uuid"
    }

    fun generateApiKeyIdString(): String {
        val uuid = UUID.randomUUID().toString().replace("-", "").uppercase()
        return "AK$uuid"
    }

    open suspend fun create(expireAt: Long? = null, requestedAccountUid: UUID? = null, name: String? = null): ApiKeyItem {
        val accountUid = accessControlService.resolveManagedAccountUid(requestedAccountUid)
        val existingKeys = apiKeyStorage.findByAccountUid(accountUid)
        if (existingKeys.size >= MAX_API_KEYS_PER_ACCOUNT) {
            logger.warn("Account {} has reached the maximum number of api keys", accountUid)
            throw ApiKeyLimitExceededException(
                "Account has reached the maximum number of API keys ($MAX_API_KEYS_PER_ACCOUNT). Delete an existing key to create a new one."
            )
        }
        val item = ApiKeyItem(
            apiKey = generateApiKeyString(),
            apiKeyId = generateApiKeyIdString(),
            accountUid = accountUid,
            createdByUid = userSecurityContext.getCurrentUserUid(),
            expireAt = expireAt,
            name = name
        )
        apiKeyStorage.save(item)
        return item
    }

    open suspend fun findByApiKeyId(apiKeyId: String): ApiKeyItem {
        val apiKeyRecord = apiKeyStorage.findByApiKeyId(apiKeyId)
            ?: throw ObjectNotFoundException("API key not found: $apiKeyId")
        if (!accessControlService.canManageApiKey(apiKeyRecord)) {
            logger.warn("Illegal access error for the user: ${userSecurityContext.getCurrentUserUid()} and key: ${apiKeyRecord.apiKeyId}")
            throw ObjectNotFoundException("API key not found") // Hide that we found the key
        }
        return apiKeyRecord
    }

    open suspend fun findByAccountUid(accountUid: UUID): List<ApiKeyItem> {
        val targetUid = if (userSecurityContext.hasRootPermission()) accountUid
                        else userSecurityContext.getAccountUid()
        accessControlService.ensureAccountRegionAccessible(targetUid)
        return apiKeyStorage.findByAccountUid(targetUid)
    }

    open suspend fun findForCurrentAccount(): List<ApiKeyItem> {
        return apiKeyStorage.findByAccountUid(userSecurityContext.getAccountUid())
    }

    open suspend fun findByCreatedByUid(createdByUid: UUID): List<ApiKeyItem> {
        if (!accessControlService.canManageUser(createdByUid)) {
            logger.warn("Illegal access error for the user: ${userSecurityContext.getCurrentUserUid()} accessing user $createdByUid")
            throw IllegalAccessException("Access denied for user ${userSecurityContext.getCurrentUserUid()} accessing user $createdByUid")
        }
        return apiKeyStorage.findByCreatedByUid(createdByUid)
    }

    open suspend fun deleteByApiKeyId(apiKeyId: String): ApiKeyItem {
        val apiKeyRecord = findByApiKeyId(apiKeyId)
        apiKeyStorage.delete(apiKeyRecord.apiKey)
        return apiKeyRecord
    }

    open suspend fun delete(apiKey: String): ApiKeyItem {
        val apiKeyRecord = apiKeyStorage.findByApiKey(apiKey)
            ?: throw ObjectNotFoundException("API key not found")
        if (!accessControlService.canManageApiKey(apiKeyRecord)) {
            logger.warn("Illegal access error for the user: ${userSecurityContext.getCurrentUserUid()} and key: ${apiKeyRecord.apiKeyId}")
            throw ObjectNotFoundException("API key not found") // Hide that we found the key
        }
        apiKeyStorage.delete(apiKeyRecord.apiKey)
        return apiKeyRecord
    }
}
