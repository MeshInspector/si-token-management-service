package io.smileinspector.tokenservice.auth

import io.micronaut.core.annotation.NonNull
import io.micronaut.core.annotation.Nullable
import io.micronaut.core.order.Ordered
import io.micronaut.http.HttpRequest
import io.micronaut.security.authentication.Authentication
import io.micronaut.security.token.validator.TokenValidator
import io.smileinspector.tokenservice.client.dto.PermissionsResponse
import io.smileinspector.tokenservice.controller.internal.HEALTH_CHECK_PATH
import io.smileinspector.tokenservice.service.ACCOUNT_NAME_ATTR
import io.smileinspector.tokenservice.service.ACCOUNT_UID_ATTR
import io.smileinspector.tokenservice.service.RAW_TOKEN_ATTR
import io.smileinspector.tokenservice.service.REGION_RESTRICTED_ACCESS_ATTR
import io.smileinspector.tokenservice.service.USER_DISABLED_ATTR
import io.smileinspector.tokenservice.service.USER_EMAIL_ATTR
import io.smileinspector.tokenservice.service.USER_UID_ATTR
import io.smileinspector.tokenservice.service.UsersService
import jakarta.inject.Singleton
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.reactive.asPublisher
import org.reactivestreams.Publisher
import org.slf4j.LoggerFactory

@Singleton
class ExternalPermissionsTokenValidator(private val usersService: UsersService) :
    TokenValidator<HttpRequest<*>>, Ordered {

    private val log = LoggerFactory.getLogger(this::class.java)

    override fun getOrder(): Int = Ordered.HIGHEST_PRECEDENCE

    override fun validateToken(
        token: @NonNull String,
        request: @Nullable HttpRequest<*>,
    ): @NonNull Publisher<Authentication> =
        flow {
                if (request?.path == HEALTH_CHECK_PATH) return@flow // Do not load UMS on status page
                runCatching { usersService.getCurrentUserInfo("Bearer $token") }
                    .onSuccess { emit(buildAuth(it, token)) }
                    .onFailure {
                        log.error(
                            "ExternalPermissionsTokenValidator => External auth failed: {}",
                            it.message,
                            it,
                        )
                    }
            }
            .asPublisher()

    private fun buildAuth(response: PermissionsResponse, rawToken: String): Authentication =
        Authentication.build(
            response.username,
            response.permissions.map { it.permissionCode },
            mapOf(
                USER_UID_ATTR to response.userUid,
                USER_EMAIL_ATTR to response.userEmail,
                USER_DISABLED_ATTR to response.disabled,
                ACCOUNT_UID_ATTR to response.accountUid,
                ACCOUNT_NAME_ATTR to response.accountName,
                RAW_TOKEN_ATTR to rawToken,
                REGION_RESTRICTED_ACCESS_ATTR to response.regionRestrictedAccess,
            ),
        )
}
