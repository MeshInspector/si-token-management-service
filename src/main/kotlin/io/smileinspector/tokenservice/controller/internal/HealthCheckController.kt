package io.smileinspector.tokenservice.controller.internal

import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Produces
import io.micronaut.security.annotation.Secured
import io.micronaut.security.rules.SecurityRule
import io.smileinspector.tokenservice.dto.HealthCheckResponse
import io.smileinspector.tokenservice.repository.PublicTokenStorage
import io.swagger.v3.oas.annotations.Hidden
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

const val HEALTH_CHECK_PATH = "/v1/tokens/health"

@Controller
@Secured(SecurityRule.IS_ANONYMOUS)
@Hidden
open class HealthCheckController(private val publicTokenStorage: PublicTokenStorage) {

    private val logger = LoggerFactory.getLogger(this::class.java)

    @Get("/status")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun status(): HttpResponse<HealthCheckResponse> = HttpResponse.ok(HealthCheckResponse())

    @Get(HEALTH_CHECK_PATH)
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun health(): HttpResponse<HealthCheckResponse> =
        try {
            publicTokenStorage.ping()
            HttpResponse.ok(HealthCheckResponse())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error("Database health check failed", e)
            HttpResponse.status<HealthCheckResponse>(HttpStatus.SERVICE_UNAVAILABLE)
                .body(HealthCheckResponse(status = "DOWN", message = "Database is unavailable"))
        }
}
