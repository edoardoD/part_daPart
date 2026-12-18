package it.officina.kernel.cnc

import com.fazecast.jSerialComm.SerialPort
import it.officina.kernel.api.model.*
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RealCncTransportsTest {

    @Test
    fun `watchfolder transport writes atomically, lists, and reads back G-code`(@TempDir tempDir: Path) = runTest {
        val machine = Machine(
            id = MachineId("CNC-WF"),
            manufacturerAndModel = "Haas VF-2",
            protocol = MachineProtocol.ETHERNET_FTP,
            hourlyCost = HourlyCost(85.0),
            historizedProductCount = 0,
            workerStatus = MachineWorkerStatus.IDLE,
            endpointPath = tempDir.toAbsolutePath().toString(),
        )
        val transport = WatchfolderCncTransport(resolveMachine = { machine })

        assertTrue(transport.supports(machine))

        val gcode = "%\nO1001 (TEST)\nM30\n%\n"
        val res = transport.sendProgram(
            machineId = machine.id,
            fileName = "O1001.nc",
            content = gcode,
            expectedSha256 = Sha256Hash("a3f9000000000000000000000000000000000000000000000000000000000001"),
            mode = CncTransferMode.OVERWRITE_ACTIVE,
        )
        assertTrue(res.success)
        assertTrue(Files.isRegularFile(tempDir.resolve("O1001.nc")))

        val listed = transport.listMachineMemoryFiles(machine.id)
        assertEquals(1, listed.size)
        assertEquals("O1001.nc", listed.first().fileName)

        val received = transport.receiveProgram(machine.id, "O1001.nc")
        assertEquals(gcode, received.content)
    }

    @Test
    fun `tcp socket transport sends program over real localhost socket`() = runTest {
        ServerSocket(0).use { server ->
            val port = server.localPort
            val latch = CountDownLatch(1)
            var receivedPayload = ""
            val serverThread = Thread {
                server.accept().use { client ->
                    receivedPayload = client.getInputStream().bufferedReader(Charsets.ISO_8859_1).readText()
                    latch.countDown()
                }
            }.apply { isDaemon = true; start() }

            val machine = Machine(
                id = MachineId("CNC-TCP"),
                manufacturerAndModel = "Mazak TCP",
                protocol = MachineProtocol.TCP_SOCKET,
                hourlyCost = HourlyCost(100.0),
                historizedProductCount = 0,
                workerStatus = MachineWorkerStatus.IDLE,
                endpointPath = "127.0.0.1:$port",
            )
            val transport = TcpSocketCncTransport(resolveMachine = { machine })
            assertTrue(transport.supports(machine))

            val gcode = "%\nO2002\nM30\n%\n"
            val result = transport.sendProgram(
                machineId = machine.id,
                fileName = "O2002.nc",
                content = gcode,
                expectedSha256 = Sha256Hash("a3f9000000000000000000000000000000000000000000000000000000000002"),
                mode = CncTransferMode.OVERWRITE_ACTIVE,
            )
            assertTrue(result.success)
            assertTrue(latch.await(3, TimeUnit.SECONDS))
            assertEquals(gcode, receivedPayload)
            serverThread.join(1000)
        }
    }

    @Test
    fun `serial parser supports query string and legacy colon formats`() {
        val serial = SerialRs232CncTransport(resolveMachine = { null })

        val qCfg = serial.parseSerialConfig("COM3?baud=19200&mode=8E1&flow=RTSCTS")
        assertEquals("COM3", qCfg.portName)
        assertEquals(19200, qCfg.baudRate)
        assertEquals(8, qCfg.dataBits)
        assertEquals(SerialPort.EVEN_PARITY, qCfg.parity)
        assertEquals(SerialPort.ONE_STOP_BIT, qCfg.stopBits)
        assertEquals(SerialPort.FLOW_CONTROL_RTS_ENABLED or SerialPort.FLOW_CONTROL_CTS_ENABLED, qCfg.flowControl)

        val legacyCfg = serial.parseSerialConfig("COM2:9600,7,N,2")
        assertEquals("COM2", legacyCfg.portName)
        assertEquals(9600, legacyCfg.baudRate)
        assertEquals(7, legacyCfg.dataBits)
        assertEquals(SerialPort.NO_PARITY, legacyCfg.parity)
        assertEquals(SerialPort.TWO_STOP_BITS, legacyCfg.stopBits)
    }

    @Test
    fun `routing transport selects watchfolder when directory exists and falls back to mock for demo endpoints`(@TempDir tempDir: Path) = runTest {
        val realWfMachine = Machine(
            id = MachineId("CNC-REAL"),
            manufacturerAndModel = "Real",
            protocol = MachineProtocol.ETHERNET_FTP,
            hourlyCost = HourlyCost(90.0),
            historizedProductCount = 0,
            workerStatus = MachineWorkerStatus.IDLE,
            endpointPath = tempDir.toAbsolutePath().toString(),
        )
        val demoMachine = Machine(
            id = MachineId("CNC-DEMO"),
            manufacturerAndModel = "Demo",
            protocol = MachineProtocol.ETHERNET_FTP,
            hourlyCost = HourlyCost(90.0),
            historizedProductCount = 0,
            workerStatus = MachineWorkerStatus.IDLE,
            endpointPath = "\\\\192.168.10.99\\nonexistent_demo_share",
        )
        val machines = mapOf(realWfMachine.id to realWfMachine, demoMachine.id to demoMachine)
        val resolver: suspend (MachineId) -> Machine? = { id -> machines[id] }

        val router = RoutingCncTransport(
            resolveMachine = resolver,
            transports = listOf(
                WatchfolderCncTransport(resolver),
                FtpCncTransport(resolver),
                TcpSocketCncTransport(resolver),
                SerialRs232CncTransport(resolver),
            ),
            fallback = MockDemoCncTransport(),
        )

        val realRes = router.sendProgram(
            realWfMachine.id,
            "O3003.nc",
            "G00 X0\n",
            Sha256Hash("a3f9000000000000000000000000000000000000000000000000000000000003"),
            CncTransferMode.OVERWRITE_ACTIVE,
        )
        assertTrue(realRes.message.contains("Watchfolder"))

        val demoRes = router.sendProgram(
            demoMachine.id,
            "O4004.nc",
            "G00 X0\n",
            Sha256Hash("a3f9000000000000000000000000000000000000000000000000000000000004"),
            CncTransferMode.OVERWRITE_ACTIVE,
        )
        assertTrue(demoRes.message.contains("caricato in memoria attiva"))
    }
}
