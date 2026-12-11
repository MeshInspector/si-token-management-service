package io.smileinspector.tokenservice.exceptions

open class RetryableExternalServiceException(message: String? = null, cause: Throwable? = null): RuntimeException(message, cause)
