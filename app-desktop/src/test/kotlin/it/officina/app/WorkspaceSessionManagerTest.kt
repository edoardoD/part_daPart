package it.officina.app

import it.officina.adapter.licensing.Ed25519LicenseSigner
import it.officina.kernel.api.licensing.DemoLicensePreset
import it.officina.kernel.api.licensing.LicenseStatus
import it.officina.kernel.api.licensing.SignedLicensePayload
import it.officina.kernel.api.model.*
import it.officina.mod.customers.CustomerType
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class WorkspaceSessionManagerTest {

    @Test
    fun `isolates clean production workspace from demo showroom and preserves real data across switches and demo reset`(
        @TempDir rootDir: Path,
        @TempDir watchfolderDir: Path,
    ) = runTest {
        WorkspaceSessionManager(rootDir.toFile()).use { manager ->
            // 1. Brand-new install: starts in clean PRODUCTION_WORKSPACE with onboarding pending and 30-day Trial
            val initialProfile = manager.getProfile()
            assertFalse(initialProfile.onboardingCompleted)
            assertEquals(WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE, initialProfile.activeMode)

            val prodPorts = manager.activePortsFlow.value
            val initialMachines = prodPorts.machineUseCases.listMachines(PageRequest(pageSize = 25))
            assertEquals(0, initialMachines.totalCount, "Real production workspace must start empty, without fake demo machines")

            val trialCert = prodPorts.licenseUseCases.getCertificate()
            assertEquals(LicenseStatus.TRIAL, trialCert.status)
            assertEquals(3, trialCert.maxMachines)

            // 2. Test real Watchfolder connection diagnostics
            val okConn = prodPorts.cncDiscoveryUseCase.testConnection(
                MachineProtocol.ETHERNET_FTP,
                watchfolderDir.toAbsolutePath().toString(),
            )
            assertTrue(okConn.reachable)
            val failConn = prodPorts.cncDiscoveryUseCase.testConnection(
                MachineProtocol.ETHERNET_FTP,
                watchfolderDir.resolve("non_existent_folder").toAbsolutePath().toString(),
            )
            assertFalse(failConn.reachable)

            // 3. Complete onboarding and register a real workshop machine
            val onboarded = manager.completeOnboarding(
                companyName = "Officina Meccanica Romagna S.r.l.",
                targetMode = WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE,
            )
            assertTrue(onboarded.onboardingCompleted)
            assertEquals("Officina Meccanica Romagna S.r.l.", onboarded.companyName)

            prodPorts.machineUseCases.registerMachine(
                id = MachineId("CNC-REAL-01"),
                manufacturerAndModel = "Mazak VCN-530C",
                protocol = MachineProtocol.ETHERNET_FTP,
                hourlyCost = HourlyCost(88.0),
                endpointPath = watchfolderDir.toAbsolutePath().toString(),
            )
            assertEquals(1, prodPorts.machineUseCases.listMachines(PageRequest(pageSize = 25)).totalCount)

            // 4. Switch to DEMO_SHOWROOM: 12 seeded demo machines appear
            manager.switchMode(WorkspaceEnvironmentMode.DEMO_SHOWROOM)
            val demoPorts = manager.activePortsFlow.value
            val demoMachines = demoPorts.machineUseCases.listMachines(PageRequest(pageSize = 25))
            assertEquals(12, demoMachines.totalCount)
            assertTrue(demoMachines.items.none { it.id.value == "CNC-REAL-01" })

            // Mutate demo and reset it
            demoPorts.machineUseCases.registerMachine(
                id = MachineId("CNC-TEMP-99"),
                manufacturerAndModel = "Temp Demo",
                protocol = MachineProtocol.RS_232,
                hourlyCost = HourlyCost(50.0),
                endpointPath = "COM9",
            )
            assertEquals(13, demoPorts.machineUseCases.listMachines(PageRequest(pageSize = 25)).totalCount)

            manager.resetDemoShowroom()
            val resetDemoPorts = manager.activePortsFlow.value
            assertEquals(12, resetDemoPorts.machineUseCases.listMachines(PageRequest(pageSize = 25)).totalCount)

            // 5. Switch back to PRODUCTION_WORKSPACE: customer's real machine is 100% intact!
            manager.switchMode(WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE)
            val restoredProdPorts = manager.activePortsFlow.value
            val restoredMachines = restoredProdPorts.machineUseCases.listMachines(PageRequest(pageSize = 25))
            assertEquals(1, restoredMachines.totalCount)
            assertEquals("CNC-REAL-01", restoredMachines.items.first().id.value)
            assertTrue(Files.isRegularFile(rootDir.resolve("workspace_settings.json")))
        }
    }

    @Test
    fun `demo presets and signed Ed25519 lic upgrades enforce maxMachines and Lego modules with zero data loss`(
        @TempDir rootDir: Path,
    ) = runTest {
        val kp = Ed25519LicenseSigner.generateKeyPairBase64()
        System.setProperty("officina.license.publicKey", kp.publicKeyX509Base64)
        try {
            WorkspaceSessionManager(rootDir.toFile()).use { manager ->
                // 1. In DEMO_SHOWROOM: downgrade to BASE -> blocks adding machine #13 and blocks customer mutations,
                //    then upgrade back to ENTERPRISE -> all 4 seeded customers and 8 tools' spare parts remain intact!
                manager.switchMode(WorkspaceEnvironmentMode.DEMO_SHOWROOM)
                val demo = manager.activePortsFlow.value
                val customersBefore = demo.customerUseCases.listCustomers(PageRequest(pageSize = 25)).totalCount
                assertTrue(customersBefore >= 3)

                val baseRes = demo.licenseUseCases.applyDemoPreset(DemoLicensePreset.BASE)
                assertTrue(baseRes.success)
                assertFalse(baseRes.updatedCertificate!!.modules.first { it.moduleId == "mod-customers" }.enabled)
                assertFalse(baseRes.updatedCertificate!!.modules.first { it.moduleId == "mod-spare-parts" }.enabled)

                assertThrows<IllegalStateException> {
                    demo.customerUseCases.createCustomer("Nuovo", "Milano", "", CustomerType.EXTERNAL)
                }
                assertThrows<IllegalStateException> {
                    demo.machineUseCases.registerMachine(MachineId("CNC-99"), "Extra", MachineProtocol.RS_232, HourlyCost(60.0), "COM1")
                }

                // Upgrade back to Enterprise -> zero data lost!
                val entRes = demo.licenseUseCases.applyDemoPreset(DemoLicensePreset.ENTERPRISE)
                assertTrue(entRes.success)
                assertEquals(customersBefore, demo.customerUseCases.listCustomers(PageRequest(pageSize = 25)).totalCount)

                // 2. In PRODUCTION_WORKSPACE: demo presets are rejected, real signed Ed25519 .lic upgrades cleanly!
                manager.switchMode(WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE)
                val prod = manager.activePortsFlow.value
                assertFalse(prod.licenseUseCases.applyDemoPreset(DemoLicensePreset.ENTERPRISE).success)

                prod.machineUseCases.registerMachine(MachineId("CNC-01"), "Mazak 1", MachineProtocol.RS_232, HourlyCost(80.0), "COM1")
                prod.machineUseCases.registerMachine(MachineId("CNC-02"), "Mazak 2", MachineProtocol.RS_232, HourlyCost(80.0), "COM2")
                prod.machineUseCases.registerMachine(MachineId("CNC-03"), "Mazak 3", MachineProtocol.RS_232, HourlyCost(80.0), "COM3")
                // Trial allows max 3 machines -> 4th is blocked!
                assertThrows<IllegalStateException> {
                    prod.machineUseCases.registerMachine(MachineId("CNC-04"), "Mazak 4", MachineProtocol.RS_232, HourlyCost(80.0), "COM4")
                }

                val currentCert = prod.licenseUseCases.getCertificate()
                val signedLic = Ed25519LicenseSigner.signCertificate(
                    payload = SignedLicensePayload(
                        productKey = "PART-PRO5-2027-REAL",
                        planName = "Piano Officina Pro",
                        maxMachines = 6,
                        expiresAtEpochMs = System.currentTimeMillis() + 365L * 24 * 3600 * 1000L,
                        expiresAtLabel = "31/12/2028",
                        boundRequestCode = currentCert.requestCode,
                        enabledModuleIds = setOf("kernel-dnc", "mod-spare-parts"),
                    ),
                    privateKeyPkcs8Base64 = kp.privateKeyPkcs8Base64,
                )

                val importRes = prod.licenseUseCases.importOfflineLicense(signedLic)
                assertTrue(importRes.success, importRes.message)
                assertEquals(6, importRes.updatedCertificate?.maxMachines)

                // Now CNC-04 registers cleanly and CNC-01..03 are still intact!
                prod.machineUseCases.registerMachine(MachineId("CNC-04"), "Mazak 4", MachineProtocol.RS_232, HourlyCost(80.0), "COM4")
                assertEquals(4, prod.machineUseCases.listMachines(PageRequest(pageSize = 25)).totalCount)

                // 3. Create live VACUUM INTO snapshot with 4 machines, add CNC-05, then restore snapshot -> back to 4 machines + Pre_Ripristino safety snapshot!
                val snap = requireNotNull(manager.createDatabaseSnapshot("Prima_Di_CNC05"))
                assertTrue(snap.byteSize > 4096L)

                prod.machineUseCases.registerMachine(MachineId("CNC-05"), "Mazak 5", MachineProtocol.RS_232, HourlyCost(80.0), "COM5")
                assertEquals(5, prod.machineUseCases.listMachines(PageRequest(pageSize = 25)).totalCount)

                val restoredOk = manager.restoreDatabaseSnapshot(snap.snapshotId)
                assertTrue(restoredOk)

                val afterRestorePorts = manager.activePortsFlow.value
                assertEquals(4, afterRestorePorts.machineUseCases.listMachines(PageRequest(pageSize = 25)).totalCount)
                val snapshotsAfter = manager.listDatabaseSnapshots()
                assertTrue(snapshotsAfter.size >= 2, "Must retain target snapshot plus Pre_Ripristino safety snapshot")
            }
        } finally {
            System.clearProperty("officina.license.publicKey")
        }
    }
}
