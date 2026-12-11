package io.smileinspector.tokenservice.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.micronaut.http.HttpResponse
import io.mockk.coEvery
import io.mockk.mockk
import io.smileinspector.tokenservice.client.CasesApiClient
import io.smileinspector.tokenservice.client.dto.CaseResponse
import jakarta.inject.Singleton
import java.util.UUID

@Factory
class MockCasesApiClientFactory {

    companion object {
        val mock: CasesApiClient = mockk()
    }

    @Singleton
    @Replaces(CasesApiClient::class)
    fun mockCasesApiClient(): CasesApiClient {
        return mock.apply {
            coEvery { getCase(any()) } answers {
                val code = firstArg<String>()
                HttpResponse<CaseResponse>.ok(CaseResponse(
                    code = code,
                    doctorFirstName = null,
                    doctorLastName = null,
                    patientFirstName = null,
                    patientLastName = null,
                    externalId = null,
                    description = null,
                    caseName = null,
                    status = null,
                    approvalStatus = null,
                    caseType = null,
                    isLocked = null,
                    lockedByUid = null,
                    lockedAt = null,
                    isSyncing = null,
                    syncStartedByUid = null,
                    syncStartedAt = null,
                    accountUid = UUID.fromString("00000000-0000-0000-0000-000000000002"),
                    accountName = "Test Account",
                    createdAt = null,
                    updatedAt = null,
                ))
            }
            coEvery { sharePatientLink(any(), any()) } returns HttpResponse.noContent()
        }
    }
}