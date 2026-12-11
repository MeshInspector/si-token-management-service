package io.smileinspector.tokenservice.service

import io.micronaut.context.annotation.Value
import io.smileinspector.tokenservice.auth.Permission.PATIENT_CASE_READ
import io.smileinspector.tokenservice.client.dto.CasePatientShareRequest
import io.smileinspector.tokenservice.dto.MAX_INTEGRATION_TOKEN_TTL_SECONDS
import io.smileinspector.tokenservice.dto.MAX_SERVICE_TOKEN_TTL_SECONDS
import io.smileinspector.tokenservice.dto.CreateCaseTokenRequest
import io.smileinspector.tokenservice.dto.MoveCaseTokensToRegionRequest
import io.smileinspector.tokenservice.exceptions.InvalidApiKeyException
import io.smileinspector.tokenservice.exceptions.ObjectNotFoundException
import io.smileinspector.tokenservice.exceptions.TokenLimitExceededException
import io.smileinspector.tokenservice.repository.ApiKeyStorage
import io.smileinspector.tokenservice.repository.PublicTokenStorage
import io.smileinspector.tokenservice.repository.dto.PublicTokenItem
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import java.util.UUID

const val MAX_USER_TOKENS_PER_ACCOUNT = 500 // It's enough since tokens expire within 5 min

@Singleton
class TokenService(
    val userSecurityContext: UserSecurityContext,
    val accessControlService: AccessControlService,
    val casesService: CasesService,
    val publicTokenStorage: PublicTokenStorage,
    val apiKeyStorage: ApiKeyStorage,
    val usersService: UsersService,
    @Value("\${app.user-token-ttl-ms}") val userTokenTTLMs: Long,
    @Value("\${app.user-token-reuse-threshold-ms}") val userTokenReuseThresholdMs: Long,
    @Value("\${app.integration-token-ttl-ms}") val integrationTokenTTLMs: Long,
    @Value("\${app.case-token-ttl-ms}") val caseTokenTTLMs: Long
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    fun generateTokenString(): String {
        val uuid = UUID.randomUUID().toString().replace("-", "").uppercase()
        return "pt-$uuid"
    }

    fun generateTokenIdString(): String {
        val uuid = UUID.randomUUID().toString().replace("-", "").uppercase()
        return "GR$uuid"
    }

    suspend fun findByAccountUid(accountUid: UUID): List<PublicTokenItem> {
        val targetUid = if (userSecurityContext.hasRootPermission()) accountUid
                        else userSecurityContext.getAccountUid()
        accessControlService.ensureAccountRegionAccessible(targetUid)
        return publicTokenStorage.findByAccountUid(targetUid)
    }

    suspend fun findByCreatedByUid(createdByUid: UUID): List<PublicTokenItem> {
        if (!accessControlService.canManageUser(createdByUid)) {
            logger.warn("Illegal access error for the user: ${userSecurityContext.getCurrentUserUid()} accessing user $createdByUid")
            throw IllegalAccessException("Access denied for user ${userSecurityContext.getCurrentUserUid()} accessing user $createdByUid")
        }
        return publicTokenStorage.findByCreatedByUid(createdByUid)
    }

    suspend fun findByTokenId(tokenId: String): PublicTokenItem {
        val tokens = publicTokenStorage.findByTokenId(tokenId)
        val token = tokens.firstOrNull() ?: throw ObjectNotFoundException("Token not found: $tokenId")
        if (!accessControlService.canReadToken(token)) {
            logger.warn("Illegal access attempt to tokens with tokenId $tokenId by user ${userSecurityContext.getCurrentUserUid()}")
            throw ObjectNotFoundException("Token not found: $tokenId")
        }
        return token
    }

    suspend fun deleteToken(tokenString: String) {
        val token = publicTokenStorage.findByToken(tokenString)
            ?: throw ObjectNotFoundException("Token not found")
        if (!accessControlService.canWriteToken(token)) {
            logger.warn("Illegal access attempt to tokens with token $tokenString by user ${userSecurityContext.getCurrentUserUid()}")
            throw ObjectNotFoundException("Token not found")
        }
        publicTokenStorage.delete(tokenString)
    }

    suspend fun moveCaseTokensToRegion(code: String, request: MoveCaseTokensToRegionRequest) {
        require(request.region.isNotBlank()) { "Region is required" }
        require(request.tokenIds.isNotEmpty()) { "At least one tokenId is required" }
        val tokens = request.tokenIds.distinct().flatMap { publicTokenStorage.findByTokenId(it) }
        tokens.forEach { token ->
            require(token.caseCode == code) { "Token ${token.tokenId} does not belong to case $code" }
            if (!accessControlService.canWriteToken(token)) {
                throw IllegalAccessException("Insufficient permissions to move token ${token.tokenId} of case $code")
            }
        }
        tokens.forEach { publicTokenStorage.updateRegion(it.token, request.region) }
        logger.info("Moved {} tokens of case {} to region {}", tokens.size, code, request.region)
    }

    suspend fun fetchCaseTokenClaims(): PublicTokenItem {
        val tokenString = userSecurityContext.getRawToken()
        val token = publicTokenStorage.findByToken(tokenString)
            ?: throw ObjectNotFoundException("Token not found")
        if (!accessControlService.canPatientReadToken(token)) {
            logger.warn("Illegal access attempt to tokens with token $tokenString by user ${userSecurityContext.getCurrentUserUid()}")
            throw ObjectNotFoundException("Token not found")
        }
        return token
    }

    suspend fun issueTokenForCase(code: String, request: CreateCaseTokenRequest?): PublicTokenItem {
        val case = casesService.getCase(code) ?: throw ObjectNotFoundException("Case not found: $code")
        if (!accessControlService.canShareCase(case)) {
            throw IllegalAccessException("Illegal Access: insufficient permissions to share this case")
        }
        val filePaths = request?.filePaths.orEmpty()
        val tokenRecord = PublicTokenItem(
            token = generateTokenString(),
            accountUid = case.accountUid,
            caseCode = code,
            filePaths = filePaths,
            tokenId = generateTokenIdString(),
            createdByUid = userSecurityContext.getCurrentUserUid(),
            createdAt = System.currentTimeMillis(),
            permissionsAllowed = listOf(PATIENT_CASE_READ),
            expireAt = System.currentTimeMillis() + caseTokenTTLMs,
            region = request?.region,
        )
        publicTokenStorage.save(tokenRecord)
        casesService.sharePatientLink(
            code,
            CasePatientShareRequest(
                ref = tokenRecord.token,
                filePaths = filePaths,
                revisionUid = request?.revisionUid,
                revisionName = request?.revisionName,
                expireAt = tokenRecord.expireAt,
            )
        )
        return tokenRecord
    }

    suspend fun issueTokenForApiKey(
        apiKey: String,
        requestedPermissions: List<String>,
        caseCode: String?,
        filePaths: List<String> = emptyList(),
        ttlSeconds: Long? = null,
    ): PublicTokenItem {
        require(filePaths.isEmpty() || caseCode != null) { "filePaths can only be restricted together with caseCode" }
        require(ttlSeconds == null || ttlSeconds in 1..MAX_INTEGRATION_TOKEN_TTL_SECONDS) {
            "ttlSeconds must be from 1 to $MAX_INTEGRATION_TOKEN_TTL_SECONDS"
        }
        val ttlMs = ttlSeconds?.let { it * 1000 } ?: integrationTokenTTLMs
        val apiKeyRecord = apiKeyStorage.findByApiKey(apiKey)
            ?: throw InvalidApiKeyException("API key not found")
        if (apiKeyRecord.expireAt?.let { it <= System.currentTimeMillis() } == true) {
            throw InvalidApiKeyException("API key ${apiKeyRecord.apiKeyId} has expired")
        }

        val serviceUser = usersService.findServiceUser(apiKeyRecord.accountUid)
            ?: throw ObjectNotFoundException("Account ${apiKeyRecord.accountUid} has no API integration service user")
        if (serviceUser.disabled) {
            throw IllegalAccessException("The service user of account ${apiKeyRecord.accountUid} is disabled")
        }

        val allowedPermissions = serviceUser.permissions.map { it.permissionCode }
        val grantedPermissions = if (requestedPermissions.isEmpty()) {
            allowedPermissions
        } else {
            val notAllowed = requestedPermissions - allowedPermissions.toSet()
            if (notAllowed.isNotEmpty()) {
                logger.warn(
                    "API key {} requested permissions the service user does not have: {}",
                    apiKeyRecord.apiKeyId,
                    notAllowed,
                )
                throw IllegalAccessException("The service user is not allowed to use permissions: $notAllowed")
            }
            requestedPermissions
        }

        val existingTokens = publicTokenStorage.findUserTokensNotCreatedByRootByAccountUid(apiKeyRecord.accountUid)
        val reusableToken = existingTokens.find {
            it.userUid == serviceUser.userUid
                && it.caseCode == caseCode
                && it.filePaths.orEmpty().toSet() == filePaths.toSet()
                && it.permissionsAllowed.toSet() == grantedPermissions.toSet()
                && it.expireAt != null && hasLifetime(it, ttlMs)
                && it.expireAt - System.currentTimeMillis() > userTokenReuseThresholdMs
        }
        if (reusableToken != null) return reusableToken

        if (existingTokens.size >= MAX_USER_TOKENS_PER_ACCOUNT) {
            logger.warn("Account {} has reached the maximum number of tokens", apiKeyRecord.accountUid)
            throw TokenLimitExceededException(
                "Account has reached the maximum number of live tokens ($MAX_USER_TOKENS_PER_ACCOUNT). Retry once an issued token expires."
            )
        }

        val createdAt = System.currentTimeMillis()
        val tokenRecord = PublicTokenItem(
            token = generateTokenString(),
            accountUid = apiKeyRecord.accountUid,
            userUid = serviceUser.userUid,
            caseCode = caseCode,
            filePaths = filePaths,
            tokenId = generateTokenIdString(),
            createdByUid = serviceUser.userUid,
            createdAt = createdAt,
            permissionsAllowed = grantedPermissions,
            expireAt = createdAt + ttlMs,
        )
        publicTokenStorage.save(tokenRecord)
        return tokenRecord
    }

    // expireAt is stored in whole seconds for the DynamoDB TTL, createdAt in milliseconds
    private fun hasLifetime(token: PublicTokenItem, ttlMs: Long): Boolean {
        val lifetime = token.expireAt!! - token.createdAt
        return lifetime > ttlMs - 1000 && lifetime <= ttlMs
    }

    suspend fun issueTokenForService(
        accountUid: UUID,
        userUid: UUID,
        permissions: List<String>,
        ttlSeconds: Long,
    ): PublicTokenItem {
        require(ttlSeconds in 1..MAX_SERVICE_TOKEN_TTL_SECONDS) {
            "ttlSeconds must be from 1 to $MAX_SERVICE_TOKEN_TTL_SECONDS"
        }
        val tokenRecord = PublicTokenItem(
            token = generateTokenString(),
            accountUid = accountUid,
            userUid = userUid,
            tokenId = generateTokenIdString(),
            createdByUid = userUid,
            permissionsAllowed = permissions,
            expireAt = System.currentTimeMillis() + ttlSeconds * 1000,
        )
        publicTokenStorage.save(tokenRecord)
        logger.info("Issued a service token {} for user {} of account {}", tokenRecord.tokenId, userUid, accountUid)
        return tokenRecord
    }

    suspend fun issueTokenForUser(userUid: UUID, apiKey: String?): PublicTokenItem {
        return if (userSecurityContext.hasRootPermission()) {
            issueTokenForUserByRootAdmin(userUid)
        } else {
            issueTokenForUserByAccountOwner(userUid, apiKey ?: throw IllegalArgumentException("API key is required for account admin to issue user token"))
        }
    }

    suspend fun issueTokenForUserByAccountOwner(userUid: UUID, apiKey: String): PublicTokenItem {
        if (!accessControlService.canManageUser(userUid)) {
            logger.warn("Illegal access: user ${userSecurityContext.getCurrentUserUid()} cannot issue token for user $userUid")
            throw IllegalAccessException("Access denied: cannot issue token for user $userUid")
        }
        val apiKeyRecord = apiKeyStorage.findByApiKey(apiKey) ?: throw ObjectNotFoundException("API key not found")
        if (apiKeyRecord.accountUid != userSecurityContext.getAccountUid()) {
            logger.warn("Illegal access: api key ${apiKeyRecord.apiKeyId} does not belong to account ${userSecurityContext.getAccountUid()}")
            throw IllegalAccessException("API key does not belong to the caller's account")
        }
        val existingTokens = publicTokenStorage.findUserTokensNotCreatedByRootByAccountUid(userSecurityContext.getAccountUid())
        val existingToken = existingTokens.find { // Do not create the token each time
            it.userUid == userUid
                    && it.createdByUid == userSecurityContext.getCurrentUserUid()
                    && (it.expireAt == null || it.expireAt - System.currentTimeMillis() > userTokenReuseThresholdMs)
        }
        if (existingToken != null) return existingToken
        if (existingTokens.size >= MAX_USER_TOKENS_PER_ACCOUNT) { // Rate limiting
            logger.warn("User ${userSecurityContext.getCurrentUserUid()} has reached the maximum number of tokens (${MAX_USER_TOKENS_PER_ACCOUNT}) and cannot issue another one")
            throw IllegalStateException("User has reached the maximum number of tokens and cannot issue another one")
        }
        val permissionsToAllow = usersService.getUserInfo(userUid).permissions.map { it.permissionCode }

        val tokenRecord = PublicTokenItem(
            token = generateTokenString(),
            accountUid = apiKeyRecord.accountUid,
            userUid = userUid,
            tokenId = generateTokenIdString(),
            createdByUid = userSecurityContext.getCurrentUserUid(),
            createdAt = System.currentTimeMillis(),
            permissionsAllowed = permissionsToAllow,
            expireAt = System.currentTimeMillis() + userTokenTTLMs
        )
        publicTokenStorage.save(tokenRecord)
        return tokenRecord
    }

    suspend fun issueTokenForUserByRootAdmin(userUid: UUID): PublicTokenItem {
        require(userSecurityContext.hasRootPermission()) { "Only root admin can issue token for user without API key" }
        // No rate limiting, not affecting account owner tokens, no token re-use
        val userInfo = usersService.getUserInfo(userUid)
        accessControlService.ensureAccountRegionAccessible(userInfo.accountUid)
        val permissionsToAllow = userInfo.permissions.map { it.permissionCode }

        val tokenRecord = PublicTokenItem(
            token = generateTokenString(),
            accountUid = userInfo.accountUid,
            userUid = userUid,
            tokenId = generateTokenIdString(),
            createdByUid = userSecurityContext.getCurrentUserUid(),
            createdAt = System.currentTimeMillis(),
            permissionsAllowed = permissionsToAllow,
            expireAt = System.currentTimeMillis() + userTokenTTLMs,
            createdByRoot = true
        )
        publicTokenStorage.save(tokenRecord)
        return tokenRecord
    }
}
