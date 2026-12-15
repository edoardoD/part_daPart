package it.officina.kernel.cnc

import it.officina.kernel.api.model.*
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.security.MessageDigest

class CncTransportDecoratorsTest {

    @Test
    fun `sha256 guard rejects tampered gcode and accepts verified gcode`() = runTest {
        val transport = Sha256GuardCncDecorator(GcodeSanitizerCncDecorator(MockDemoCncTransport()))
        val gcode = "%\nO4410\nN10 G90 G54\nM30\n"
        val realSha = MessageDigest.getInstance("SHA-256")
            .digest(gcode.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val ok = transport.sendProgram(
            machineId = MachineId("CNC-01"),
            fileName = "O4410_OP10.nc",
            content = gcode,
            expectedSha256 = Sha256Hash(realSha),
            mode = CncTransferMode.OVERWRITE_ACTIVE,
        )
        assertTrue(ok.success)
        assertTrue(ok.sha256Verified)

        val tampered = transport.sendProgram(
            machineId = MachineId("CNC-01"),
            fileName = "O4410_OP10.nc",
            content = gcode + "N999 G00 Z-999\n",
            expectedSha256 = Sha256Hash("0000000000000000000000000000000000000000000000000000000000000000"),
            mode = CncTransferMode.OVERWRITE_ACTIVE,
        )
        assertFalse(tampered.success)
        assertFalse(tampered.sha256Verified)
    }
}
