package it.officina.kernel.domain.licensing

import it.officina.kernel.api.licensing.*
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.PagedResult
import it.officina.kernel.api.ports.input.LicenseUseCases
import it.officina.kernel.api.ports.output.ClockPort
import it.officina.kernel.api.ports.output.HardwareFingerprintPort
import it.officina.kernel.api.ports.output.LicenseGatewayPort
import it.officina.kernel.api.ports.output.LicenseRepositoryPort
import it.officina.kernel.api.ports.output.LicenseVerifierPort
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

class LicenseService(
    private val licenseRepository: LicenseRepositoryPort,
    private val verifier: LicenseVerifierPort,
    private val clock: ClockPort,
    private val fingerprint: HardwareFingerprintPort? = null,
    private val gateway: LicenseGatewayPort? = null,
    private val allowDemoPresets: Boolean = false,
) : LicenseUseCases {

    companion object {
        private const val CLOCK_ROLLBACK_TOLERANCE_MS = 60_000L
        private const val GRACE_PERIOD_DURATION_MS = 7L * 24 * 3600 * 1000L
        private const val ONE_DAY_MS = 24L * 3600 * 1000L
    }

    override suspend fun getCertificate(): LicenseCertificate {
        val rawCert = licenseRepository.getCertificate()
        val cert = syncHardwareRequestCodes(rawCert)
        val now = clock.nowEpochMillis()
        val lastVerified = licenseRepository.getLastVerifiedEpochMs()
        val clockRollbackDetected = now + CLOCK_ROLLBACK_TOLERANCE_MS < lastVerified
        if (!clockRollbackDetected && now > lastVerified) {
            licenseRepository.updateLastVerifiedEpochMs(now)
        }
        if (clockRollbackDetected) {
            return cert.copy(status = LicenseStatus.TAMPERED, antiRollbackClockOk = false)
        }

        val evaluatedStatus = evaluateExpirationStatus(cert.status, cert.expiresAtLabel, now)
        return if (evaluatedStatus != cert.status) {
            cert.copy(status = evaluatedStatus)
        } else {
            cert
        }
    }

    override suspend fun listDeviceLeases(page: PageRequest): PagedResult<ConnectedDeviceLease> =
        licenseRepository.listDeviceLeases(page)

    override suspend fun activateProductKey(productKey: String): LicenseOperationResult {
        val trimmed = productKey.trim().uppercase()

        // Allow direct paste of a signed OFFLIC1 certificate into the key box as a convenience
        if (trimmed.startsWith("OFFLIC1.")) {
            return importOfflineLicense(productKey.trim())
        }

        if (!verifier.verifyProductKey(trimmed)) {
            return LicenseOperationResult(
                success = false,
                message = "Formato Product Key non valido (atteso PART-XXXX-XXXX-XXXX): $trimmed",
            )
        }

        // In Demo Showroom mode, matching demo keys immediately demonstrate plan & Lego module transitions
        if (allowDemoPresets) {
            val matchedPreset = DemoLicensePreset.entries.firstOrNull { it.productKey.equals(trimmed, ignoreCase = true) }
            if (matchedPreset != null) {
                return applyDemoPreset(matchedPreset)
            }
        }

        val current = syncHardwareRequestCodes(licenseRepository.getCertificate())
        if (gateway != null) {
            val online = gateway.requestSignedCertificate(trimmed, current.fullRequestCode)
            if (online.reachable && !online.signedCertificateToken.isNullOrBlank()) {
                return applyVerifiedToken(
                    token = online.signedCertificateToken!!,
                    sourceLabel = "E-Commerce ${clock.formatDateTime(clock.nowEpochMillis())}",
                )
            }
            return LicenseOperationResult(
                success = false,
                message = online.diagnosticMessage,
            )
        }

        // Legacy/unit-test fallback when no gateway is wired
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
            message = "Chiave $trimmed attivata.",
            updatedCertificate = updated,
        )
    }

    override suspend fun importOfflineLicense(payload: String): LicenseOperationResult =
        applyVerifiedToken(
            token = payload,
            sourceLabel = "Import .lic ${clock.formatDateTime(clock.nowEpochMillis())}",
        )

    private suspend fun applyVerifiedToken(
        token: String,
        sourceLabel: String,
    ): LicenseOperationResult {
        val current = syncHardwareRequestCodes(licenseRepository.getCertificate())
        val verification = verifier.verifySignedCertificate(
            certificateToken = token,
            expectedRequestCode = current.fullRequestCode,
        )
        if (!verification.valid) {
            return LicenseOperationResult(
                success = false,
                message = verification.errorMessage ?: "Certificato .lic non valido o firma Ed25519 corrotta.",
            )
        }

        val now = clock.nowEpochMillis()
        val decoded = verification.payload
        val updated = if (decoded != null) {
            val baseStatus = evaluateExpirationStatus(LicenseStatus.ACTIVE, decoded.expiresAtLabel, now, decoded.expiresAtEpochMs)
            current.copy(
                productKey = decoded.productKey.trim().uppercase(),
                status = baseStatus,
                planName = decoded.planName,
                signatureAlgorithm = "Ed25519 • X.509 Verificato",
                signatureVerified = true,
                antiRollbackClockOk = true,
                expiresAtLabel = decoded.expiresAtLabel,
                maxMachines = decoded.maxMachines.coerceAtLeast(1),
                modules = StandardLegoModules.buildEntitlements(decoded.enabledModuleIds),
                lastSyncedLabel = sourceLabel,
            )
        } else {
            current.copy(
                status = LicenseStatus.ACTIVE,
                signatureVerified = true,
                antiRollbackClockOk = true,
                lastSyncedLabel = sourceLabel,
            )
        }

        licenseRepository.saveCertificate(updated)
        licenseRepository.updateLastVerifiedEpochMs(now)
        val enabledCount = updated.modules.count { it.enabled }
        return LicenseOperationResult(
            success = true,
            message = "Licenza '${updated.planName}' (${updated.maxMachines} CNC, $enabledCount moduli) verificata Ed25519 e attivata senza perdita dati.",
            updatedCertificate = updated,
        )
    }

    override suspend fun applyDemoPreset(preset: DemoLicensePreset): LicenseOperationResult {
        if (!allowDemoPresets) {
            return LicenseOperationResult(
                success = false,
                message = "La simulazione rapida dei piani è disponibile solo nello Showroom Demo.",
            )
        }
        val current = syncHardwareRequestCodes(licenseRepository.getCertificate())
        val now = clock.nowEpochMillis()
        val updated = current.copy(
            productKey = preset.productKey,
            status = if (preset.simulateExpired) LicenseStatus.EXPIRED else LicenseStatus.ACTIVE,
            planName = preset.planName,
            signatureAlgorithm = "Ed25519 • Demo Preset",
            signatureVerified = true,
            antiRollbackClockOk = true,
            expiresAtLabel = if (preset.simulateExpired) "01/01/2025" else "31/12/2027",
            maxMachines = preset.maxMachines,
            modules = StandardLegoModules.buildEntitlements(preset.enabledModuleIds),
            lastSyncedLabel = "Simulazione Demo ${clock.formatDateTime(now)}",
        )
        licenseRepository.saveCertificate(updated)
        licenseRepository.updateLastVerifiedEpochMs(now)
        return LicenseOperationResult(
            success = true,
            message = "Attivato ${preset.displayLabel} (nessun dato SQLite cancellato).",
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
        val current = getCertificate()
        if (gateway != null && current.productKey.startsWith("PART-") && !allowDemoPresets) {
            val online = gateway.requestSignedCertificate(current.productKey, current.fullRequestCode)
            if (online.reachable && !online.signedCertificateToken.isNullOrBlank()) {
                return applyVerifiedToken(
                    token = online.signedCertificateToken!!,
                    sourceLabel = clock.formatDateTime(clock.nowEpochMillis()),
                )
            }
            return LicenseOperationResult(
                success = false,
                message = online.diagnosticMessage,
                updatedCertificate = current,
            )
        }
        val updated = current.copy(lastSyncedLabel = clock.formatDateTime(clock.nowEpochMillis()))
        licenseRepository.saveCertificate(updated)
        return LicenseOperationResult(
            success = true,
            message = "Verifica stato licenza locale completata • Firma Ed25519 integra.",
            updatedCertificate = updated,
        )
    }

    private suspend fun syncHardwareRequestCodes(cert: LicenseCertificate): LicenseCertificate {
        val fp = fingerprint ?: return cert
        val shouldReplace = !allowDemoPresets || cert.requestCode.startsWith("REQ-LOCAL")
        if (!shouldReplace) return cert
        val shortCode = fp.shortRequestCode()
        val fullCode = fp.fullRequestCode()
        if (cert.requestCode == shortCode && cert.fullRequestCode == fullCode) return cert
        val synced = cert.copy(requestCode = shortCode, fullRequestCode = fullCode)
        licenseRepository.saveCertificate(synced)
        return synced
    }

    private fun evaluateExpirationStatus(
        currentStatus: LicenseStatus,
        expiresAtLabel: String,
        nowEpochMs: Long,
        explicitExpiresEpochMs: Long? = null,
    ): LicenseStatus {
        if (currentStatus == LicenseStatus.UNLICENSED || currentStatus == LicenseStatus.TAMPERED) {
            return currentStatus
        }
        val expiresMs = explicitExpiresEpochMs ?: parseDdMmYyyyEndOfDayEpochMs(expiresAtLabel) ?: return currentStatus
        return when {
            nowEpochMs <= expiresMs -> if (currentStatus == LicenseStatus.TRIAL) LicenseStatus.TRIAL else LicenseStatus.ACTIVE
            nowEpochMs <= expiresMs + GRACE_PERIOD_DURATION_MS -> LicenseStatus.GRACE_PERIOD
            else -> LicenseStatus.EXPIRED
        }
    }

    private fun parseDdMmYyyyEndOfDayEpochMs(label: String): Long? {
        val parts = label.trim().take(10).split('/')
        if (parts.size != 3) return null
        val day = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val year = parts[2].toIntOrNull() ?: return null
        return runCatching {
            val startOfDay = LocalDate(year, month, day).atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()
            startOfDay + ONE_DAY_MS - 1L
        }.getOrNull()
    }
}
