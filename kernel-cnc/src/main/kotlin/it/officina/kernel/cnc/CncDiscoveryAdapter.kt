package it.officina.kernel.cnc

import com.fazecast.jSerialComm.SerialPort
import it.officina.kernel.api.model.CncConnectionTestResult
import it.officina.kernel.api.model.CncDiscoveryResult
import it.officina.kernel.api.model.DiscoveredCncDevice
import it.officina.kernel.api.model.DiscoveredDeviceKind
import it.officina.kernel.api.model.MachineProtocol
import it.officina.kernel.api.ports.output.CncDiscoveryPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

/**
 * One-shot device discovery adapter (no background polling threads).
 * Enumerates physical RS-232 / USB-Serial ports via `jSerialComm` and performs a fast parallel
 * TCP probe on the active local /24 subnet for common CNC industrial ports.
 */
class LocalCncDiscoveryAdapter(
    private val connectTimeoutMs: Int = 220,
    private val maxConcurrentProbes: Int = 64,
) : CncDiscoveryPort {

    private data class ProbePortSpec(
        val port: Int,
        val label: String,
        val protocol: MachineProtocol,
        val endpointBuilder: (ip: String, port: Int) -> String,
    )

    private val defaultPorts = listOf(
        ProbePortSpec(21, "FTP", MachineProtocol.ETHERNET_FTP) { ip, port -> "ftp://$ip:$port/" },
        ProbePortSpec(445, "SMB / Cartella Condivisa", MachineProtocol.ETHERNET_FTP) { ip, _ -> "\\\\$ip\\dnc" },
        ProbePortSpec(4840, "OPC-UA", MachineProtocol.TCP_SOCKET) { ip, port -> "$ip:$port" },
        ProbePortSpec(8193, "Fanuc FOCAS", MachineProtocol.TCP_SOCKET) { ip, port -> "$ip:$port" },
    )

    override suspend fun scanDevices(customTcpPort: Int?): CncDiscoveryResult = withContext(Dispatchers.IO) {
        val warnings = mutableListOf<String>()
        val serialDevices = runCatching { scanSerialPorts() }
            .onFailure { warnings += "Scansione porte seriali/USB non riuscita: ${it.message}" }
            .getOrDefault(emptyList())

        val subnets = findActiveIpv4SubnetPrefixes()
        val networkDevices = if (subnets.isNotEmpty()) {
            subnets.flatMap { prefix -> scanSubnet(prefix, customTcpPort) }
        } else {
            warnings += "Nessuna interfaccia di rete IPv4 LAN attiva rilevata."
            emptyList()
        }

        CncDiscoveryResult(
            devices = serialDevices + networkDevices,
            scannedSubnet = subnets.takeIf { it.isNotEmpty() }?.joinToString(", ") { "$it.0/24" },
            warnings = warnings,
        )
    }

    private fun scanSerialPorts(): List<DiscoveredCncDevice> =
        SerialPort.getCommPorts()
            .filterNot { isOsSystemNoisePort(it) }
            .map { port ->
                val portName = port.systemPortName.orEmpty().ifBlank { port.systemPortPath.orEmpty() }
                val desc = listOfNotNull(
                    port.descriptivePortName?.takeIf { it.isNotBlank() },
                    port.portDescription?.takeIf { it.isNotBlank() && it != port.descriptivePortName },
                ).joinToString(" • ").ifBlank { "Porta seriale / USB-Seriale" }

                DiscoveredCncDevice(
                    id = "serial:$portName",
                    displayName = portName,
                    detail = desc,
                    suggestedProtocol = MachineProtocol.RS_232,
                    suggestedEndpointPath = "$portName?baud=9600&mode=7E2&flow=XONXOFF",
                    kind = DiscoveredDeviceKind.SERIAL_PORT,
                )
            }

    private fun isOsSystemNoisePort(port: SerialPort): Boolean {
        val name = port.systemPortName.orEmpty().lowercase()
        val desc = "${port.descriptivePortName.orEmpty()} ${port.portDescription.orEmpty()}".lowercase()
        val isMac = System.getProperty("os.name").orEmpty().lowercase().contains("mac")

        // macOS: only keep real USB-Serial / hardware USB adapters (filters out tty.*, debug-console, Bluetooth SPP like cu.ALTOBT2)
        if (isMac) {
            if (name.startsWith("tty.")) return true
            val isUsbSerial = port.vendorID > 0 ||
                "usb" in name ||
                "slab" in name ||
                "wch" in name ||
                "usb" in desc ||
                "ftdi" in desc ||
                "prolific" in desc ||
                "cp210" in desc ||
                "ch340" in desc
            if (!isUsbSerial) return true
        }

        // macOS & Windows noise: virtual Bluetooth / Modem / Intel AMT virtual serial ports
        return "bluetooth" in name ||
            "bluetooth" in desc ||
            "active management" in desc ||
            "intel(r) amt" in desc ||
            "modem" in desc
    }

    private suspend fun scanSubnet(
        subnetPrefix: String,
        customTcpPort: Int?,
    ): List<DiscoveredCncDevice> = coroutineScope {
        val portsToProbe = buildList {
            addAll(defaultPorts)
            if (customTcpPort != null && customTcpPort in 1..65535 && none { it.port == customTcpPort }) {
                add(
                    ProbePortSpec(
                        port = customTcpPort,
                        label = "TCP Custom",
                        protocol = MachineProtocol.TCP_SOCKET,
                    ) { ip, port -> "$ip:$port" },
                )
            }
        }

        val semaphore = Semaphore(maxConcurrentProbes)
        val tasks = (1..254).flatMap { hostOctet ->
            val ip = "$subnetPrefix.$hostOctet"
            portsToProbe.map { spec ->
                async {
                    semaphore.withPermit {
                        if (isTcpPortOpen(ip, spec.port)) {
                            DiscoveredCncDevice(
                                id = "net:$ip:${spec.port}",
                                displayName = "$ip:${spec.port} (${spec.label})",
                                detail = "Rilevato in LAN • ${spec.protocol.displayName}",
                                suggestedProtocol = spec.protocol,
                                suggestedEndpointPath = spec.endpointBuilder(ip, spec.port),
                                kind = DiscoveredDeviceKind.NETWORK_ENDPOINT,
                            )
                        } else {
                            null
                        }
                    }
                }
            }
        }

        tasks.awaitAll().filterNotNull()
    }

    private fun isTcpPortOpen(ip: String, port: Int): Boolean =
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), connectTimeoutMs)
            }
            true
        }.getOrDefault(false)

    private fun findActiveIpv4SubnetPrefixes(): List<String> {
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }
            .getOrDefault(emptyList())
        return interfaces
            .asSequence()
            .filter { iface ->
                runCatching { iface.isUp && !iface.isLoopback && !iface.isVirtual }.getOrDefault(false) &&
                    !isVirtualNetworkInterface(iface)
            }
            .flatMap { it.inetAddresses.toList().asSequence() }
            .filterIsInstance<Inet4Address>()
            .filter { addr -> !addr.isLoopbackAddress && addr.isSiteLocalAddress }
            .mapNotNull { addr ->
                val parts = addr.hostAddress.split(".")
                if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}" else null
            }
            .distinct()
            .toList()
    }

    private fun isVirtualNetworkInterface(iface: NetworkInterface): Boolean {
        val name = iface.name.orEmpty().lowercase()
        val display = iface.displayName.orEmpty().lowercase()
        val virtualPrefixes = listOf("bridge", "utun", "awdl", "llw", "vmnet", "vnic", "docker", "veth")
        val virtualKeywords = listOf("hyper-v", "vethernet", "virtualbox", "vmware", "wsl", "teredo", "docker", "loopback", "tap-", "tun")
        return virtualPrefixes.any { name.startsWith(it) } ||
            virtualKeywords.any { it in name || it in display }
    }

    override suspend fun testConnection(
        protocol: MachineProtocol,
        endpointPath: String,
    ): CncConnectionTestResult = withContext(Dispatchers.IO) {
        val clean = endpointPath.trim()
        val startNs = System.nanoTime()
        fun elapsedMs(): Long = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

        if (clean.isEmpty()) {
            return@withContext CncConnectionTestResult(
                reachable = false,
                protocol = protocol,
                endpointPath = clean,
                latencyMs = 0L,
                diagnosticMessage = "Inserisci un percorso cartella, indirizzo IP:porta o porta seriale COM.",
            )
        }

        when (protocol) {
            MachineProtocol.ETHERNET_FTP -> {
                if (clean.startsWith("ftp://", ignoreCase = true)) {
                    runCatching {
                        val uri = URI(clean)
                        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("Host FTP non valido")
                        val port = if (uri.port > 0) uri.port else 21
                        val userInfo = uri.userInfo?.split(":", limit = 2)
                        val user = userInfo?.getOrNull(0)?.ifBlank { "anonymous" } ?: "anonymous"
                        val pass = userInfo?.getOrNull(1) ?: ""
                        val ftp = FTPClient().apply {
                            defaultTimeout = 2_500
                            connectTimeout = 2_500
                            setDataTimeout(java.time.Duration.ofMillis(2_500))
                        }
                        try {
                            ftp.connect(host, port)
                            require(FTPReply.isPositiveCompletion(ftp.replyCode)) { "Risposta FTP: ${ftp.replyString?.trim()}" }
                            require(ftp.login(user, pass)) { "Login FTP rifiutato per '$user'" }
                            CncConnectionTestResult(
                                reachable = true,
                                protocol = protocol,
                                endpointPath = clean,
                                latencyMs = elapsedMs(),
                                diagnosticMessage = "Server FTP CNC raggiungibile su $host:$port (${elapsedMs()} ms).",
                            )
                        } finally {
                            runCatching { if (ftp.isConnected) ftp.disconnect() }
                        }
                    }.getOrElse { err ->
                        CncConnectionTestResult(
                            reachable = false,
                            protocol = protocol,
                            endpointPath = clean,
                            latencyMs = elapsedMs(),
                            diagnosticMessage = "Connessione FTP non riuscita: ${err.message}",
                        )
                    }
                } else {
                    runCatching {
                        val dir = Path.of(clean)
                        when {
                            !Files.exists(dir) -> CncConnectionTestResult(
                                reachable = false,
                                protocol = protocol,
                                endpointPath = clean,
                                latencyMs = elapsedMs(),
                                diagnosticMessage = "Cartella Watchfolder/SMB non trovata: verifica che il percorso esista o sia montato.",
                            )
                            !Files.isDirectory(dir) -> CncConnectionTestResult(
                                reachable = false,
                                protocol = protocol,
                                endpointPath = clean,
                                latencyMs = elapsedMs(),
                                diagnosticMessage = "Il percorso indicato non è una cartella valida.",
                            )
                            !Files.isWritable(dir) -> CncConnectionTestResult(
                                reachable = false,
                                protocol = protocol,
                                endpointPath = clean,
                                latencyMs = elapsedMs(),
                                diagnosticMessage = "Cartella trovata ma in sola lettura (permessi di scrittura mancanti).",
                            )
                            else -> CncConnectionTestResult(
                                reachable = true,
                                protocol = protocol,
                                endpointPath = clean,
                                latencyMs = elapsedMs(),
                                diagnosticMessage = "Cartella Watchfolder pronta e scrivibile (${elapsedMs()} ms).",
                            )
                        }
                    }.getOrElse { err ->
                        CncConnectionTestResult(
                            reachable = false,
                            protocol = protocol,
                            endpointPath = clean,
                            latencyMs = elapsedMs(),
                            diagnosticMessage = "Percorso non valido: ${err.message}",
                        )
                    }
                }
            }

            MachineProtocol.TCP_SOCKET, MachineProtocol.PROFIBUS -> {
                runCatching {
                    val stripped = clean.removePrefix("tcp://").removePrefix("profibus://").substringBefore("/")
                    val host = stripped.substringBefore(":")
                    val port = stripped.substringAfter(":", "").toIntOrNull()
                        ?: error("Specifica host e porta nel formato IP:PORTA (es. 192.168.10.50:8193)")
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(host, port), 2_200)
                    }
                    CncConnectionTestResult(
                        reachable = true,
                        protocol = protocol,
                        endpointPath = clean,
                        latencyMs = elapsedMs(),
                        diagnosticMessage = "Endpoint ${protocol.displayName} $host:$port raggiungibile (${elapsedMs()} ms).",
                    )
                }.getOrElse { err ->
                    CncConnectionTestResult(
                        reachable = false,
                        protocol = protocol,
                        endpointPath = clean,
                        latencyMs = elapsedMs(),
                        diagnosticMessage = "Endpoint ${protocol.displayName} non raggiungibile: ${err.message}",
                    )
                }
            }

            MachineProtocol.RS_232 -> {
                runCatching {
                    val portName = clean.substringBefore("?").substringBefore(":").trim()
                    val available = SerialPort.getCommPorts()
                    val matched = available.firstOrNull {
                        it.systemPortName.equals(portName, ignoreCase = true) ||
                            it.systemPortPath.equals(portName, ignoreCase = true)
                    }
                    if (matched != null) {
                        CncConnectionTestResult(
                            reachable = true,
                            protocol = protocol,
                            endpointPath = clean,
                            latencyMs = elapsedMs(),
                            diagnosticMessage = "Porta seriale ${matched.systemPortName} rilevata (${matched.descriptivePortName}).",
                        )
                    } else {
                        val names = available.mapNotNull { it.systemPortName }.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "nessuna porta rilevata"
                        CncConnectionTestResult(
                            reachable = false,
                            protocol = protocol,
                            endpointPath = clean,
                            latencyMs = elapsedMs(),
                            diagnosticMessage = "Porta '$portName' non presente sul PC (porte rilevate: $names).",
                        )
                    }
                }.getOrElse { err ->
                    CncConnectionTestResult(
                        reachable = false,
                        protocol = protocol,
                        endpointPath = clean,
                        latencyMs = elapsedMs(),
                        diagnosticMessage = "Verifica seriale RS-232 fallita: ${err.message}",
                    )
                }
            }
        }
    }
}
