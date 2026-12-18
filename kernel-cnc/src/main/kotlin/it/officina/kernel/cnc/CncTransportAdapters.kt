package it.officina.kernel.cnc

import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.output.CncTransportPort
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.MessageDigest

/**
 * Phase 1 Demo CNC Transport Simulator (`MockDemoCncTransport`).
 * Simulates isolated machine memory and `TO_CNC` / `FROM_CNC` transfers.
 */
class MockDemoCncTransport : CncTransportPort {

    private val memoryByMachine = mutableMapOf<MachineId, List<CncMemoryFile>>()

    private fun defaultMemoryFiles(machineId: MachineId): List<CncMemoryFile> = listOf(
        CncMemoryFile(
            fileName = "O4410_NEW.nc",
            modifiedLabel = "Modificato in macchina oggi 07:45",
            lineCount = 18,
            badgeLabel = "Nuovo • REV 001",
            content = """
                %
                O4410 (ACQUISITO DA ${machineId.value} - OTTIMIZZATO IN MACCHINA)
                N10 G90 G54 G17 G40 G49 G80
                N20 T04 M06 (FRESA D16 4T CARBIDE)
                N30 S3400 M03
                N40 G00 X0.0 Y0.0 Z50.0
                N50 G43 H04 Z5.0 M08
                N60 G01 Z-12.5 F480
                N70 G41 D04 X24.0 Y18.0 F720
                N80 G01 X116.0 Y18.0
                N90 G03 X122.0 Y24.0 I0.0 J6.0
                N100 G01 X122.0 Y77.0
                N110 G40 G00 Z50.0 M09
                N120 M30
                %
            """.trimIndent() + "\n",
        ),
        CncMemoryFile(
            fileName = "O4410_TEST_BORING.nc",
            modifiedLabel = "Modificato ieri 17:12",
            lineCount = 11,
            badgeLabel = "Bozza macchina",
            content = """
                %
                O4410 (TEST ALESATURA SEDE H7 - ${machineId.value})
                N10 G90 G55 G17 G40 G49 G80
                N20 T08 M06 (ALESATORE D32 H7)
                N30 S950 M03
                N40 G00 X60.0 Y45.0 Z30.0
                N50 G43 H08 Z5.0 M08
                N60 G85 Z-28.0 R2.0 F140
                N70 G80 G00 Z50.0 M09
                N80 M30
                %
            """.trimIndent() + "\n",
        ),
    )

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult {
        delay(120)
        val modeDesc = when (mode) {
            CncTransferMode.OVERWRITE_ACTIVE -> "caricato in memoria attiva"
            CncTransferMode.QUEUE_DEFERRED -> "accodato in Coda DNC (invio differito)"
        }
        return CncTransferResult(
            success = true,
            machineId = machineId,
            fileName = fileName,
            sha256Verified = true,
            message = "$fileName $modeDesc su ${machineId.value} • SHA-256 ✓ ${expectedSha256.shortDigest}",
        )
    }

    override suspend fun listMachineMemoryFiles(machineId: MachineId): List<CncMemoryFile> =
        memoryByMachine[machineId] ?: defaultMemoryFiles(machineId)

    override suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile {
        delay(100)
        val files = listMachineMemoryFiles(machineId)
        return files.firstOrNull { it.fileName == fileName } ?: files.first()
    }
}

/**
 * Decorator Pattern (Refactoring.Guru): sanitizes G-code (ASCII/ISO-8859-1, no BOM, LF/CRLF normalization)
 * before handing off to the underlying `CncTransportPort`.
 */
class GcodeSanitizerCncDecorator(
    private val delegate: CncTransportPort,
) : CncTransportPort by delegate {

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult {
        val sanitized = content
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        return delegate.sendProgram(machineId, fileName, sanitized, expectedSha256, mode)
    }
}

/**
 * Decorator Pattern (Refactoring.Guru): enforces SHA-256 integrity verification before `TO_CNC`.
 */
class Sha256GuardCncDecorator(
    private val delegate: CncTransportPort,
) : CncTransportPort by delegate {

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult {
        val actualSha = computeSha256(content)
        val matches = actualSha.equals(expectedSha256.value, ignoreCase = true)
        if (!matches) {
            return CncTransferResult(
                success = false,
                machineId = machineId,
                fileName = fileName,
                sha256Verified = false,
                message = "Integrità SHA-256 fallita prima dell'invio TO_CNC!",
            )
        }
        return delegate.sendProgram(machineId, fileName, content, Sha256Hash(actualSha), mode)
    }

    private fun computeSha256(content: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(content.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

/**
 * Decorator Pattern (Refactoring.Guru): tracks live in-flight `TO_CNC` / `FROM_CNC` transfers
 * so the WorkshopStatusBar and license upgrade guard know the real active transfer count.
 */
class TransferTrackingCncDecorator(
    private val delegate: CncTransportPort,
) : CncTransportPort by delegate {

    private val _activeTransfers = MutableStateFlow(0)
    val activeTransfers: StateFlow<Int> = _activeTransfers.asStateFlow()

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult {
        _activeTransfers.update { it + 1 }
        return try {
            delegate.sendProgram(machineId, fileName, content, expectedSha256, mode)
        } finally {
            _activeTransfers.update { (it - 1).coerceAtLeast(0) }
        }
    }

    override suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile {
        _activeTransfers.update { it + 1 }
        return try {
            delegate.receiveProgram(machineId, fileName)
        } finally {
            _activeTransfers.update { (it - 1).coerceAtLeast(0) }
        }
    }
}
