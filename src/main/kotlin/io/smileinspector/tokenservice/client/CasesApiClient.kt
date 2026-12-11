package io.smileinspector.tokenservice.client

import io.micronaut.http.HttpResponse
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Post
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.ResponseClosedException
import io.micronaut.retry.annotation.Retryable
import io.smileinspector.tokenservice.client.dto.CasePatientShareRequest
import io.smileinspector.tokenservice.client.dto.CaseResponse

@Retryable(attempts = "3", delay = "100ms", includes = [ResponseClosedException::class])
@Client(id = "cases-api")
interface CasesApiClient {
    @Get("/v1/cases/{code}") suspend fun getCase(code: String): HttpResponse<CaseResponse>

    @Post("/v1/cases/{code}/revisions/patient-share")
    suspend fun sharePatientLink(code: String, @Body request: CasePatientShareRequest): HttpResponse<Unit>
}
