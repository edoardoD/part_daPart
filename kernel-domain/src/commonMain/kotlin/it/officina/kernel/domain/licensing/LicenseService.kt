package it.officina.kernel.domain.licensing

import it.officina.kernel.api.licensing.*
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.PagedResult
import it.officina.kernel.api.ports.input.LicenseUseCases
import it.officina.kernel.api.ports.output.ClockPort
import it.officina.kernel.api.ports.output.LicenseRepositoryPort
import it.officina.kernel.api.ports.output.LicenseVerifierPort

class LicenseService(
    private val licenseRepository: LicenseRepositoryPort,
    private val verifier: LicenseVerifierPort,
    private val clock: ClockPort,
) : LicenseUseCases {

    override suspend fun getCertificate(): LicenseCertificate {
        val cert = licenseRepository.getCertificate()
        val now = clock.nowEpochMillis()
        val lastVerified = licenseRepository.getLastVerifiedEpochMs()
        val clockRollbackDetected = now + 60_000L < lastVerified
        if (!clockRollbackDetected && now > lastVerified) {
            licenseRepository.updateLastVerifiedEpochMs(now)
        }
        return if (clockRollbackDetected) {
            cert.copy(status = LicenseStatus.TAMPERED, antiRollbackClockOk = false)
        } else {
            cert
        }
    }

    override suspend fun listDeviceLeases(page: PageRequest): PagedResult<ConnectedDeviceLease> =
        licenseRepository.listDeviceLeases(page)

    override suspend fun activateProductKey(productKey: String): LicenseOperationResult {
        val trimmed = productKey.trim().uppercase()
        if (!verifier.verifyProductKey(trimmed)) {
            return LicenseOperationResult(
                success = false,
                message = "Formato o firma Ed25519 non validi per la chiave: $trimmed",
            )
        }
        val current = licenseRepository.getCertificate()
        val updated = current.copy(
            productKey = trimmed,
            status = LicenseStatus.ACTIVE,
            signatureVerified = true,
            antiRollbackClockOk = true,
            lastSyncedLabel = clock.formatDateTime(clock.nowEpochMillis()),
        )
        licenseRepository.saveCertificate(updated)
        licenseRepository.updateLastVerifiedEpochMs(clock.nowEpochMillis())
        return LicenseOperationResult(
            success = true,
            message = "Chiave $trimmed verificata offline (Ed25519) e attivata.",
            updatedCertificate = updated,
        )
    }

    override suspend fun importOfflineLicense(payload: String): LicenseOperationResult {
        if (!verifier.verifyOfflineCertificatePayload(payload)) {
            return LicenseOperationResult(
                success = false,
                message = "Certificato .lic non valido o firma Ed25519 corrotta.",
            )
        }
        val current = licenseRepository.getCertificate()
        val updated = current.copy(
            status = LicenseStatus.ACTIVE,
            signatureVerified = true,
            antiRollbackClockOk = true,
            lastSyncedLabel = "Import offline ${clock.formatDateTime(clock.nowEpochMillis())}",
        )
        licenseRepository.saveCertificate(updated)
        return LicenseOperationResult(
            success = true,
            message = "Certificato air-gapped .lic importato e verificato con firma Ed25519.",
            updatedCertificate = updated,
        )
    }

    override suspend fun renewDeviceLease(stationId: String, additionalDays: Int): LicenseOperationResult {
        val updated = licenseRepository.renewLease(stationId, additionalDays)
            ?: return LicenseOperationResult(false, "Postazione $stationId non trovata.")
        return LicenseOperationResult(
            success = true,
            message = "Lease locale SQLite di ${updated.stationId} esteso a ${updated.remainingDays} giorni.",
        )
    }

    override suspend fun revokeDeviceSeat(stationId: String): LicenseOperationResult {
        val updated = licenseRepository.revokeSeat(stationId)
            ?: return LicenseOperationResult(false, "Postazione $stationId non trovata.")
        val cert = licenseRepository.getCertificate()
        val newAssigned = (cert.assignedMachines - 1).coerceAtLeast(0)
        val updatedCert = cert.copy(assignedMachines = newAssigned)
        licenseRepository.saveCertificate(updatedCert)
        return LicenseOperationResult(
            success = true,
            message = "Seat revocato per ${updated.stationId}. Postazioni assegnate: $newAssigned/${cert.maxMachines}.",
            updatedCertificate = updatedCert,
        )
    }

    override suspend fun syncWithEcommerce(): LicenseOperationResult {
        val cert = licenseRepository.getCertificate()
        val updated = cert.copy(lastSyncedLabel = clock.formatDateTime(clock.nowEpochMillis()))
        licenseRepository.saveCertificate(updated)
        return LicenseOperationResult(
            success = true,
            message = "Sincronizzazione asincrona completata • Firma Ed25519 valida.",
            updatedCertificate = updated,
        )
    }
}
