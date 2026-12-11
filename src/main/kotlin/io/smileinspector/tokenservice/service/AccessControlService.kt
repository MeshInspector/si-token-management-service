package io.smileinspector.tokenservice.service

import io.smileinspector.tokenservice.auth.Permission
import io.smileinspector.tokenservice.client.dto.Case
import io.smileinspector.tokenservice.region.RegionRestrictedAccountsProvider
import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import io.smileinspector.tokenservice.repository.dto.PublicTokenItem
import jakarta.inject.Singleton
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory
import java.util.UUID

@Singleton
open class AccessControlService(
    private val userSecurityContext: UserSecurityContext,
    private val usersService: UsersService,
    private val regionRestrictedAccountsProvider: RegionRestrictedAccountsProvider,
) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    open suspend fun canAccessAccountRegion(accountUid: UUID): Boolean {
        if (!userSecurityContext.isRegionRestricted()) return true
        if (accountUid == userSecurityContext.getAccountUid()) return true
        val restrictedAccountUids = try {
            regionRestrictedAccountsProvider.get()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("Region restricted accounts are unavailable, denying access", e)
            throw IllegalAccessException("Account regions cannot be verified")
        }
        return accountUid !in restrictedAccountUids
    }

    open suspend fun ensureAccountRegionAccessible(accountUid: UUID) {
        if (!canAccessAccountRegion(accountUid)) {
            logger.warn("Region restricted user ${userSecurityContext.getCurrentUserUid()} attempted to access account $accountUid")
            throw IllegalAccessException("Access to account $accountUid is restricted by region")
        }
    }

    private suspend fun hasRootAccessTo(accountUid: UUID): Boolean =
        hasRootPermission() && canAccessAccountRegion(accountUid)

    open suspend fun canShareCase(case: Case): Boolean {
        val hasRootPermission = hasRootAccessTo(case.accountUid)
        val isSameAccount = case.accountUid == userSecurityContext.getAccountUid()
        return hasRootPermission || (isSameAccount && userSecurityContext.hasPermission(Permission.CASES_WRITE))
    }

    open suspend fun canReadToken(token: PublicTokenItem): Boolean {
        val hasRootPermission = hasRootAccessTo(token.accountUid)
        val isSameAccount = token.accountUid == userSecurityContext.getAccountUid()
        return hasRootPermission || (isSameAccount && userSecurityContext.hasPermission(Permission.CASES_READ))
    }

    open suspend fun canPatientReadToken(token: PublicTokenItem): Boolean {
        val hasRootPermission = hasRootAccessTo(token.accountUid)
        val isSameAccount = token.accountUid == userSecurityContext.getAccountUid()
        val hasAnyCaseReadPermission = userSecurityContext.hasPermission(Permission.PATIENT_CASE_READ) || userSecurityContext.hasPermission(Permission.CASES_READ)
        return hasRootPermission || (isSameAccount && hasAnyCaseReadPermission)
    }

    open suspend fun canWriteToken(token: PublicTokenItem): Boolean {
        val hasRootPermission = hasRootAccessTo(token.accountUid)
        val isSameAccount = token.accountUid == userSecurityContext.getAccountUid()
        val createdByCurrentUser = token.createdByUid == userSecurityContext.getCurrentUserUid()
        val isAccountAdmin = userSecurityContext.hasAccountAdminPermission()
        return hasRootPermission || (isSameAccount && (createdByCurrentUser || isAccountAdmin))
    }

    open suspend fun resolveManagedAccountUid(requestedAccountUid: UUID?): UUID {
        val ownAccountUid = userSecurityContext.getAccountUid()
        if (requestedAccountUid == null || requestedAccountUid == ownAccountUid) return ownAccountUid
        if (!hasRootPermission()) {
            throw IllegalAccessException("Only a root admin may act on behalf of account $requestedAccountUid")
        }
        ensureAccountRegionAccessible(requestedAccountUid)
        return requestedAccountUid
    }

    open suspend fun canManageApiKey(apiKey: ApiKeyItem): Boolean {
        val hasRootPermission = hasRootAccessTo(apiKey.accountUid)
        val isSameAccount = apiKey.accountUid == userSecurityContext.getAccountUid()
        val isAccountAdmin = userSecurityContext.hasAccountAdminPermission()
        return hasRootPermission || (isSameAccount && isAccountAdmin)
    }

    open suspend fun canManageUser(userUid: UUID): Boolean {
        val targetUser = usersService.getUserByUid(userUid)
        val hasRootPermission = targetUser.accountUid?.let { hasRootAccessTo(it) } ?: hasRootPermission()
        val isSameAccount = targetUser.accountUid == userSecurityContext.getAccountUid()
        val isAccountAdmin = userSecurityContext.hasAccountAdminPermission()
        return hasRootPermission || (isSameAccount && isAccountAdmin)
    }

    open fun hasRootPermission(): Boolean = userSecurityContext.hasRootPermission()
}
