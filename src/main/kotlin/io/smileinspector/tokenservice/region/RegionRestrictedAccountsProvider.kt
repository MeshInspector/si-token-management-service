package io.smileinspector.tokenservice.region

import io.micronaut.context.annotation.Value
import io.smileinspector.tokenservice.client.UsersApiClient
import jakarta.inject.Singleton
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

@Singleton
open class RegionRestrictedAccountsProvider(
    private val usersApiClient: UsersApiClient,
    @Value("\${region-restricted-accounts.cache-ttl-seconds:60}") private val cacheTtlSeconds: Long,
) {
    private data class Cached(val accountUids: Set<UUID>, val loadedAt: Long)

    private val cached = AtomicReference<Cached?>(null)

    open suspend fun get(): Set<UUID> {
        val now = System.currentTimeMillis()
        cached.get()?.takeIf { now - it.loadedAt < cacheTtlSeconds * 1000 }?.let { return it.accountUids }
        val accountUids = usersApiClient.getRegionRestrictedAccounts().body()?.accountUids
            ?: throw IllegalStateException("UMS returned no region restricted account uids")
        return accountUids.toSet().also { cached.set(Cached(it, now)) }
    }

    open fun invalidateAll() {
        cached.set(null)
    }
}
