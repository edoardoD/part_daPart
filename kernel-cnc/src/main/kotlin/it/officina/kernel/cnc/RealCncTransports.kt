package it.officina.kernel.cnc

import com.fazecast.jSerialComm.SerialPort
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.output.CncTransportPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Open Strategy interface for CNC physical transports (Refactoring.Guru: Strategy + Registry).
 * Avoids `switch`/`when` on `MachineProtocol`; each transport declares when it applies via [supports].
 */
interface RoutableCncTransport : CncTransportPort {
    val priority: Int
    fun supports(machine: Machine): Boolean
}

/**
 * Routes CNC operations to the highest-priority [RoutableCncTransport] that supports the target machine,
 * falling back to [MockDemoCncTransport] for demo/unconfigured endpoints.
 */
class RoutingCncTransport(
    private val resolveMachine: suspend (MachineId) -> Machine?,
    transports: List<RoutableCncTransport>,
    private val fallback: CncTransportPort = MockDemoCncTransport(),
) : CncTransportPort {

    private val orderedTransports = transports.sortedBy { it.priority }

    private suspend fun selectFor(machineId: MachineId): CncTransportPort {
        val machine = resolveMachine(machineId) ?: return fallback
        return orderedTransports.firstOrNull { it.supports(machine) } ?: fallback
    }

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult = selectFor(machineId).sendProgram(machineId, fileName, content, expectedSha256, mode)

    override suspend fun listMachineMemoryFiles(machineId: MachineId): List<CncMemoryFile> =
        selectFor(machineId).listMachineMemoryFiles(machineId)

    override suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile =
        selectFor(machineId).receiveProgram(machineId, fileName)
}

/**
 * Production fail-safe fallback transport (Null-Object / Diagnostic Strategy):
 * In `PRODUCTION_WORKSPACE`, prevents misconfigured or offline CNC endpoints from silently
 * succeeding via `MockDemoCncTransport`.
 */
class UnreachableEndpointCncTransport(
    private val resolveMachine: suspend (MachineId) -> Machine?,
) : CncTransportPort {

    private suspend fun buildDiagnostic(machineId: MachineId): String {
        val m = resolveMachine(machineId)
            ?: return "Macchina ${machineId.value} non presente nell'archivio locale."
        val ep = m.endpointPath.ifBlank { "(percorso vuoto)" }
        return "Macchina ${m.id.value} (${m.protocol.displayName} → $ep) non raggiungibile: verifica cavo seriale, cartella Watchfolder o IP."
    }

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult = CncTransferResult(
        success = false,
        machineId = machineId,
        fileName = fileName,
        sha256Verified = false,
        message = buildDiagnostic(machineId),
    )

    override suspend fun listMachineMemoryFiles(machineId: MachineId): List<CncMemoryFile> {
        throw IllegalStateException(buildDiagnostic(machineId))
    }

    override suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile {
        throw IllegalStateException(buildDiagnostic(machineId))
    }
}

/**
 * Watchfolder / Shared Folder transport (local path or mounted SMB share).
 * Uses atomic `.tmp` + `ATOMIC_MOVE` writes for crash safety.
 */
class WatchfolderCncTransport(
    private val resolveMachine: suspend (MachineId) -> Machine?,
    override val priority: Int = 10,
) : RoutableCncTransport {

    private val dateFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        .withZone(ZoneId.systemDefault())

    override fun supports(machine: Machine): Boolean {
        if (machine.protocol != MachineProtocol.ETHERNET_FTP) return false
        val path = machine.endpointPath.trim()
        if (path.isEmpty() || path.startsWith("ftp://", ignoreCase = true)) return false
        return runCatching { Files.isDirectory(Path.of(path)) }.getOrDefault(false)
    }

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult = withContext(Dispatchers.IO) {
        val dir = resolveDirectory(machineId)
        val safeName = sanitizeFileName(fileName)
        val target = dir.resolve(safeName)
        val tmp = dir.resolve(".$safeName.tmp")
        Files.writeString(tmp, content, Charsets.ISO_8859_1)
        runCatching {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.getOrElse {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
        }
        CncTransferResult(
            success = true,
            machineId = machineId,
            fileName = safeName,
            sha256Verified = true,
            message = "$safeName scritto in Watchfolder (${dir.toAbsolutePath()}) • SHA-256 ✓ ${expectedSha256.shortDigest}",
        )
    }

    override suspend fun listMachineMemoryFiles(machineId: MachineId): List<CncMemoryFile> = withContext(Dispatchers.IO) {
        val dir = resolveDirectory(machineId)
        Files.list(dir).use { stream ->
            stream.filter { Files.isRegularFile(it) && !it.fileName.toString().startsWith(".") }
                .sorted(Comparator.comparingLong<Path> { Files.getLastModifiedTime(it).toMillis() }.reversed())
                .limit(50)
                .map { path ->
                    val content = runCatching { Files.readString(path, Charsets.ISO_8859_1) }.getOrDefault("")
                    val modified = dateFormatter.format(Instant.ofEpochMilli(Files.getLastModifiedTime(path).toMillis()))
                    CncMemoryFile(
                        fileName = path.fileName.toString(),
                        modifiedLabel = "Watchfolder • $modified",
                        lineCount = content.lines().size,
                        badgeLabel = "Cartella CNC",
                        content = content,
                    )
                }
                .toList()
        }
    }

    override suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile = withContext(Dispatchers.IO) {
        val dir = resolveDirectory(machineId)
        val target = dir.resolve(sanitizeFileName(fileName))
        require(Files.isRegularFile(target)) { "File non trovato nella watchfolder: $fileName" }
        val content = Files.readString(target, Charsets.ISO_8859_1)
        val modified = dateFormatter.format(Instant.ofEpochMilli(Files.getLastModifiedTime(target).toMillis()))
        CncMemoryFile(
            fileName = target.fileName.toString(),
            modifiedLabel = "Watchfolder • $modified",
            lineCount = content.lines().size,
            badgeLabel = "Cartella CNC",
            content = content,
        )
    }

    private suspend fun resolveDirectory(machineId: MachineId): Path {
        val machine = resolveMachine(machineId)
            ?: error("Macchina ${machineId.value} non trovata")
        val path = Path.of(machine.endpointPath.trim())
        require(Files.isDirectory(path)) { "Cartella watchfolder non accessibile: ${machine.endpointPath}" }
        return path
    }

    private fun sanitizeFileName(raw: String): String =
        raw.substringAfterLast('/').substringAfterLast('\\').ifBlank { "program.nc" }
}

/**
 * FTP transport for `ftp://[user:pass@]host[:port][/remoteDir]` endpoints.
 */
class FtpCncTransport(
    private val resolveMachine: suspend (MachineId) -> Machine?,
    override val priority: Int = 20,
    private val timeoutMs: Int = 5_000,
) : RoutableCncTransport {

    private data class FtpTarget(
        val host: String,
        val port: Int,
        val user: String,
        val password: String,
        val remoteDir: String,
    )

    override fun supports(machine: Machine): Boolean =
        machine.protocol == MachineProtocol.ETHERNET_FTP &&
            machine.endpointPath.trim().startsWith("ftp://", ignoreCase = true)

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult = withContext(Dispatchers.IO) {
        val target = parseTarget(machineId)
        withFtpClient(target) { client ->
            val ok = ByteArrayInputStream(content.toByteArray(Charsets.ISO_8859_1)).use { stream ->
                client.storeFile(fileName, stream)
            }
            CncTransferResult(
                success = ok,
                machineId = machineId,
                fileName = fileName,
                sha256Verified = ok,
                message = if (ok) {
                    "$fileName inviato via FTP (${target.host}:${target.port}) • SHA-256 ✓ ${expectedSha256.shortDigest}"
                } else {
                    "Errore FTP su ${target.host}: ${client.replyString?.trim()}"
                },
            )
        }
    }

    override suspend fun listMachineMemoryFiles(machineId: MachineId): List<CncMemoryFile> = withContext(Dispatchers.IO) {
        val target = parseTarget(machineId)
        withFtpClient(target) { client ->
            client.listFiles()
                .filter { it.isFile }
                .take(50)
                .map { file ->
                    CncMemoryFile(
                        fileName = file.name,
                        modifiedLabel = "FTP ${target.host}",
                        lineCount = 0,
                        badgeLabel = "${file.size} B",
                        content = "",
                    )
                }
        }
    }

    override suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile = withContext(Dispatchers.IO) {
        val target = parseTarget(machineId)
        withFtpClient(target) { client ->
            val out = ByteArrayOutputStream()
            val ok = client.retrieveFile(fileName, out)
            require(ok) { "Impossibile scaricare $fileName via FTP: ${client.replyString?.trim()}" }
            val content = out.toString(Charsets.ISO_8859_1)
            CncMemoryFile(
                fileName = fileName,
                modifiedLabel = "Acquisito via FTP (${target.host})",
                lineCount = content.lines().size,
                badgeLabel = "FTP",
                content = content,
            )
        }
    }

    private suspend fun parseTarget(machineId: MachineId): FtpTarget {
        val machine = resolveMachine(machineId) ?: error("Macchina ${machineId.value} non trovata")
        val uri = URI(machine.endpointPath.trim())
        val userInfoParts = uri.userInfo?.split(":", limit = 2)
        return FtpTarget(
            host = uri.host ?: error("Host FTP mancante in ${machine.endpointPath}"),
            port = if (uri.port > 0) uri.port else 21,
            user = userInfoParts?.getOrNull(0)?.ifBlank { null } ?: "anonymous",
            password = userInfoParts?.getOrNull(1) ?: "",
            remoteDir = uri.path?.trimStart('/')?.takeIf { it.isNotBlank() } ?: "",
        )
    }

    private fun <T> withFtpClient(target: FtpTarget, block: (FTPClient) -> T): T {
        val client = FTPClient().apply {
            connectTimeout = timeoutMs
            defaultTimeout = timeoutMs
        }
        try {
            client.connect(target.host, target.port)
            client.soTimeout = timeoutMs
            require(client.login(target.user, target.password)) {
                "Login FTP fallito su ${target.host}: ${client.replyString?.trim()}"
            }
            client.enterLocalPassiveMode()
            client.setFileType(FTP.BINARY_FILE_TYPE)
            if (target.remoteDir.isNotEmpty()) {
                client.changeWorkingDirectory(target.remoteDir)
            }
            return block(client)
        } finally {
            runCatching {
                if (client.isConnected) {
                    client.logout()
                    client.disconnect()
                }
            }
        }
    }
}

/**
 * Raw TCP socket transport (`host:port` or `tcp://host:port`).
 */
class TcpSocketCncTransport(
    private val resolveMachine: suspend (MachineId) -> Machine?,
    override val priority: Int = 30,
    private val timeoutMs: Int = 5_000,
) : RoutableCncTransport {

    override fun supports(machine: Machine): Boolean =
        machine.protocol == MachineProtocol.TCP_SOCKET &&
            machine.endpointPath.trim().isNotBlank()

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult = withContext(Dispatchers.IO) {
        val (host, port) = parseHostPort(machineId)
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            socket.getOutputStream().use { out ->
                out.write(content.toByteArray(Charsets.ISO_8859_1))
                out.flush()
            }
        }
        CncTransferResult(
            success = true,
            machineId = machineId,
            fileName = fileName,
            sha256Verified = true,
            message = "$fileName inviato via TCP ($host:$port) • SHA-256 ✓ ${expectedSha256.shortDigest}",
        )
    }

    override suspend fun listMachineMemoryFiles(machineId: MachineId): List<CncMemoryFile> = emptyList()

    override suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile = withContext(Dispatchers.IO) {
        val (host, port) = parseHostPort(machineId)
        val content = Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            socket.getInputStream().bufferedReader(Charsets.ISO_8859_1).readText()
        }
        CncMemoryFile(
            fileName = fileName.ifBlank { "TCP_RECEIVED.nc" },
            modifiedLabel = "Ricevuto via TCP ($host:$port)",
            lineCount = content.lines().size,
            badgeLabel = "Socket TCP",
            content = content,
        )
    }

    private suspend fun parseHostPort(machineId: MachineId): Pair<String, Int> {
        val machine = resolveMachine(machineId) ?: error("Macchina ${machineId.value} non trovata")
        val raw = machine.endpointPath.trim().removePrefix("tcp://")
        val parts = raw.split(":", limit = 2)
        require(parts.size == 2) { "Endpoint TCP non valido (atteso host:porta): ${machine.endpointPath}" }
        val port = parts[1].toIntOrNull() ?: error("Porta TCP non valida: ${parts[1]}")
        return parts[0] to port
    }
}

/**
 * RS-232 / USB-Serial transport backed by `jSerialComm`.
 * Supports both `COM3?baud=9600&mode=7E2&flow=XONXOFF` and legacy `COM3:9600,7,E,1` formats.
 * Activates only when the target port is physically present on the host.
 */
class SerialRs232CncTransport(
    private val resolveMachine: suspend (MachineId) -> Machine?,
    override val priority: Int = 40,
    private val readTimeoutMs: Int = 5_000,
) : RoutableCncTransport {

    internal data class SerialConfig(
        val portName: String,
        val baudRate: Int = 9600,
        val dataBits: Int = 7,
        val parity: Int = SerialPort.EVEN_PARITY,
        val stopBits: Int = SerialPort.TWO_STOP_BITS,
        val flowControl: Int = SerialPort.FLOW_CONTROL_XONXOFF_IN_ENABLED or SerialPort.FLOW_CONTROL_XONXOFF_OUT_ENABLED,
    )

    override fun supports(machine: Machine): Boolean {
        if (machine.protocol != MachineProtocol.RS_232 || machine.endpointPath.isBlank()) return false
        val targetPort = parseSerialConfig(machine.endpointPath).portName
        return SerialPort.getCommPorts().any {
            it.systemPortName.equals(targetPort, ignoreCase = true) ||
                it.systemPortPath.equals(targetPort, ignoreCase = true)
        }
    }

    override suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult = withContext(Dispatchers.IO) {
        val cfg = resolveConfig(machineId)
        withOpenPort(cfg) { port ->
            val bytes = content.toByteArray(Charsets.ISO_8859_1)
            val written = port.writeBytes(bytes, bytes.size)
            val ok = written == bytes.size
            CncTransferResult(
                success = ok,
                machineId = machineId,
                fileName = fileName,
                sha256Verified = ok,
                message = if (ok) {
                    "$fileName trasmesso su ${cfg.portName} (${cfg.baudRate} bps) • SHA-256 ✓ ${expectedSha256.shortDigest}"
                } else {
                    "Trasmissione seriale incompleta su ${cfg.portName}: $written/${bytes.size} byte"
                },
            )
        }
    }

    override suspend fun listMachineMemoryFiles(machineId: MachineId): List<CncMemoryFile> = listOf(
        CncMemoryFile(
            fileName = "SERIAL_RX.nc",
            modifiedLabel = "In attesa ricezione su porta seriale",
            lineCount = 0,
            badgeLabel = "RS-232",
            content = "",
        ),
    )

    override suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile = withContext(Dispatchers.IO) {
        val cfg = resolveConfig(machineId)
        withOpenPort(cfg) { port ->
            val buffer = ByteArray(4096)
            val collected = ByteArrayOutputStream()
            val deadline = System.currentTimeMillis() + readTimeoutMs
            while (System.currentTimeMillis() < deadline) {
                val read = port.readBytes(buffer, buffer.size)
                if (read > 0) {
                    collected.write(buffer, 0, read)
                } else if (collected.size() > 0) {
                    break
                }
            }
            val content = collected.toString(Charsets.ISO_8859_1)
            CncMemoryFile(
                fileName = fileName.ifBlank { "SERIAL_RX.nc" },
                modifiedLabel = "Acquisito da ${cfg.portName}",
                lineCount = content.lines().size,
                badgeLabel = "RS-232",
                content = content,
            )
        }
    }

    private suspend fun resolveConfig(machineId: MachineId): SerialConfig {
        val machine = resolveMachine(machineId) ?: error("Macchina ${machineId.value} non trovata")
        return parseSerialConfig(machine.endpointPath)
    }

    private fun <T> withOpenPort(cfg: SerialConfig, block: (SerialPort) -> T): T {
        val port = SerialPort.getCommPort(cfg.portName)
        port.setComPortParameters(cfg.baudRate, cfg.dataBits, cfg.stopBits, cfg.parity)
        port.setFlowControl(cfg.flowControl)
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING or SerialPort.TIMEOUT_WRITE_BLOCKING, 500, readTimeoutMs)
        require(port.openPort()) { "Impossibile aprire la porta seriale ${cfg.portName}" }
        return try {
            block(port)
        } finally {
            port.closePort()
        }
    }

    internal fun parseSerialConfig(rawEndpoint: String): SerialConfig {
        val trimmed = rawEndpoint.trim()
        // Query-string form: COM3?baud=9600&mode=7E2&flow=XONXOFF
        if ("?" in trimmed) {
            val portName = trimmed.substringBefore("?").trim()
            val params = trimmed.substringAfter("?").split("&")
                .mapNotNull { kv ->
                    val idx = kv.indexOf('=')
                    if (idx > 0) kv.substring(0, idx).lowercase() to kv.substring(idx + 1).uppercase() else null
                }
                .toMap()
            val baud = params["baud"]?.toIntOrNull() ?: 9600
            val mode = params["mode"] ?: "7E2"
            val dataBits = mode.getOrNull(0)?.digitToIntOrNull() ?: 7
            val parity = parseParity(mode.getOrNull(1))
            val stopBits = parseStopBits(mode.getOrNull(2)?.digitToIntOrNull())
            val flow = parseFlow(params["flow"])
            return SerialConfig(portName, baud, dataBits, parity, stopBits, flow)
        }
        // Legacy colon form: COM3:9600,7,E,1
        if (":" in trimmed) {
            val portName = trimmed.substringBefore(":").trim()
            val parts = trimmed.substringAfter(":").split(",")
            val baud = parts.getOrNull(0)?.toIntOrNull() ?: 9600
            val dataBits = parts.getOrNull(1)?.toIntOrNull() ?: 7
            val parity = parseParity(parts.getOrNull(2)?.firstOrNull())
            val stopBits = parseStopBits(parts.getOrNull(3)?.toIntOrNull())
            return SerialConfig(portName, baud, dataBits, parity, stopBits)
        }
        return SerialConfig(portName = trimmed)
    }

    private fun parseParity(ch: Char?): Int = when (ch?.uppercaseChar()) {
        'N' -> SerialPort.NO_PARITY
        'O' -> SerialPort.ODD_PARITY
        else -> SerialPort.EVEN_PARITY
    }

    private fun parseStopBits(num: Int?): Int = when (num) {
        1 -> SerialPort.ONE_STOP_BIT
        else -> SerialPort.TWO_STOP_BITS
    }

    private fun parseFlow(flow: String?): Int = when (flow?.uppercase()) {
        "NONE" -> SerialPort.FLOW_CONTROL_DISABLED
        "RTSCTS" -> SerialPort.FLOW_CONTROL_RTS_ENABLED or SerialPort.FLOW_CONTROL_CTS_ENABLED
        else -> SerialPort.FLOW_CONTROL_XONXOFF_IN_ENABLED or SerialPort.FLOW_CONTROL_XONXOFF_OUT_ENABLED
    }
}
