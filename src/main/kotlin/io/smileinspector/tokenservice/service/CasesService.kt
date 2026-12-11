package io.smileinspector.tokenservice.service

import io.micronaut.retry.annotation.Retryable
import io.smileinspector.tokenservice.client.CasesApiClient
import io.smileinspector.tokenservice.client.dto.Case
import io.smileinspector.tokenservice.client.dto.CasePatientShareRequest
import io.smileinspector.tokenservice.exceptions.RetryableExternalServiceException
import jakarta.inject.Singleton

@Singleton
@Retryable(
    attempts = "3",
    delay = "100ms",
    includes = [RetryableExternalServiceException::class]
)
class CasesService(val casesApiClient: CasesApiClient) {

    suspend fun getCase(caseCode: String): Case? = withRetryableNetworkErrors {
        casesApiClient.getCase(caseCode).getBodyOrThrow()
    }

    /** Records the share in the case history so the portal can list the patient links. */
    suspend fun sharePatientLink(caseCode: String, request: CasePatientShareRequest) = withRetryableNetworkErrors {
        val status = casesApiClient.sharePatientLink(caseCode, request).status
        if (status.code >= 500) throw RetryableExternalServiceException("Cases API retryable failure: $status")
        if (status.code !in 200..299) throw RuntimeException("Cases API returned non-retryable status: $status")
    }
}