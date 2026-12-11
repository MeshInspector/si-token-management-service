package io.smileinspector.tokenservice.service

import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.exceptions.HttpClientException
import io.smileinspector.tokenservice.exceptions.RetryableExternalServiceException

fun <T> HttpResponse<T>.getBodyOrThrow(): T {
    val status = this.status
    if (status == HttpStatus.OK) {
        return this.body() ?: throw RuntimeException("Client API returned empty body")
    }
    if (status.code >= 500) {
        throw RetryableExternalServiceException("Client API retryable failure: $status")
    }
    throw RuntimeException("Client API returned non-retryable status: $status")
}

suspend fun <T> withRetryableNetworkErrors(block: suspend () -> T): T =
    try {
        block()
    } catch (e: HttpClientException) {
        throw RetryableExternalServiceException("External service network failure: ${e.message}", e)
    }

fun <T> HttpResponse<T>.getBodyOrThrow(accepted: Set<HttpStatus>): T {
    val status = this.status
    if (status in accepted) {
        return this.body() ?: throw RuntimeException("Client API returned empty body")
    }
    if (status.code >= 500) {
        throw RetryableExternalServiceException("Client API retryable failure: $status")
    }
    throw RuntimeException("Client API returned non-retryable status: $status")
}
