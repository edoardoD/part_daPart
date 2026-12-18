package it.officina.adapter.sqlite

import it.officina.adapter.sqlite.db.OfficinaDatabase
import it.officina.kernel.api.licensing.*
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.output.VaultStoragePort
import it.officina.mod.customers.Customer
import it.officina.mod.customers.CustomerType
import it.officina.mod.spareparts.SparePartItem
import it.officina.mod.tooling.ToolCategory
import it.officina.mod.tooling.ToolItem
import it.officina.mod.tooling.ToolUsageStatus
import kotlinx.io.Buffer
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.io.writeString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Deterministic Phase 1 Demo Seeder.
 * Populates SQLite and streams the real workshop demo photos & exploded view into the local CAS Vault.
 */
class DemoDataSeeder(
    private val db: OfficinaDatabase,
    private val vault: VaultStoragePort,
    private val resourceLoader: (String) -> java.io.InputStream?,
) {
    private val q = db.officinaQueries
    private val json = Json

    suspend fun seedIfEmpty() {
        val count = q.countMachinesFiltered("", "", 1L, "").executeAsOne()
        if (count > 0L) return

        // 1. Stream demo images into local CAS Vault via kotlinx-io
        val explodedRef = seedAsset("demo_assets/exploded_pafana_sys_d.jpg", "tooling/pafana_sys_d/exploded.jpg")
        val explodedKurtRef = seedAsset("demo_assets/exploded_kurt_dx6_125.jpg", "tooling/kurt_dx6_125/exploded.jpg")
        val explodedSandvikRef = seedAsset("demo_assets/exploded_sandvik_r390.jpg", "tooling/sandvik_r390_d50/exploded.jpg")
        val explodedSchunkHskRef = seedAsset("demo_assets/exploded_schunk_hsk63.jpg", "tooling/schunk_hsk63/exploded.jpg")
        val explodedSchunkKscRef = seedAsset("demo_assets/exploded_schunk_ksc160.jpg", "tooling/schunk_ksc160/exploded.jpg")
        val explodedGuhringRef = seedAsset("demo_assets/exploded_guhring_rt100.jpg", "tooling/guhring_rt100/exploded.jpg")
        val explodedIscarRef = seedAsset("demo_assets/exploded_iscar_f45.jpg", "tooling/iscar_f45_d63/exploded.jpg")
        val explodedDormerRef = seedAsset("demo_assets/exploded_dormer_e500.jpg", "tooling/dormer_e500_m10/exploded.jpg")
        val photo4410Op10_1 = seedAsset("demo_assets/cod4410_op10_1.jpg", "products/COD-4410/OP10/vista_1.jpg")
        val photo4410Op10_2 = seedAsset("demo_assets/cod4410_op10_2.jpg", "products/COD-4410/OP10/vista_2.jpg")
        val photo4410Op10_3 = seedAsset("demo_assets/cod4410_op10_3.jpg", "products/COD-4410/OP10/vista_3.jpg")
        val photo4410Op10_4 = seedAsset("demo_assets/cod4410_op10_4.jpg", "products/COD-4410/OP10/vista_4.jpg")
        val photo4410Op20_1 = seedAsset("demo_assets/cod4410_op20_1.jpg", "products/COD-4410/OP20/vista_1.jpg")
        val photo3108 = seedAsset("demo_assets/cod3108_op10_1.jpg", "products/COD-3108/OP10/vista_1.jpg")
        val photo5920 = seedAsset("demo_assets/cod5920_op10_1.jpg", "products/COD-5920/OP10/vista_1.jpg")
        val photo1182 = seedAsset("demo_assets/cod1182_op10_1.jpg", "products/COD-1182/OP10/vista_1.jpg")
        val photo7741 = seedAsset("demo_assets/cod7741_op10_1.jpg", "products/COD-7741/OP10/vista_1.jpg")

        // 2. Seed 12 CNC Machines (exact Stitch mockup rows 1-8 + 4 more for cursor pagination)
        val machines = listOf(
            Machine(MachineId("CNC-01"), "DMG MORI CMX 1100 V", MachineProtocol.ETHERNET_FTP, HourlyCost(85.0), 6, MachineWorkerStatus.IDLE, "", "Pronto • 8s fa", "\\\\192.168.10.21\\dnc"),
            Machine(MachineId("CNC-02"), "HAAS VF-3YT", MachineProtocol.RS_232, HourlyCost(72.0), 1, MachineWorkerStatus.TRANSFERRING, "68%", "O1042.nc → CNC", "COM2:9600,7,E,1"),
            Machine(MachineId("CNC-03"), "MAZAK INTEGREX i-200", MachineProtocol.ETHERNET_FTP, HourlyCost(110.0), 1, MachineWorkerStatus.IDLE, "", "Pronto • 12s fa", "\\\\192.168.10.23\\dnc"),
            Machine(MachineId("CNC-04"), "OKK VM5 III", MachineProtocol.PROFIBUS, HourlyCost(78.0), 0, MachineWorkerStatus.IDLE, "", "Pronto • 5s fa", "PROFIBUS-DP:04"),
            Machine(MachineId("CNC-05"), "MORI SEIKI NL2500", MachineProtocol.RS_232, HourlyCost(90.0), 0, MachineWorkerStatus.OFFLINE, "Lease 11g", "Cache locale attiva", "COM4:9600,7,E,1"),
            Machine(MachineId("CNC-06"), "DOOSAN DNM 5700", MachineProtocol.ETHERNET_FTP, HourlyCost(80.0), 0, MachineWorkerStatus.IDLE, "", "Pronto • 15s fa", "\\\\192.168.10.26\\dnc"),
            Machine(MachineId("CNC-07"), "HERMLE C 400", MachineProtocol.ETHERNET_FTP, HourlyCost(125.0), 0, MachineWorkerStatus.IDLE, "", "Pronto • 4s fa", "\\\\192.168.10.27\\dnc"),
            Machine(MachineId("CNC-08"), "INDEX G200", MachineProtocol.RS_232, HourlyCost(95.0), 0, MachineWorkerStatus.ERROR, "Timeout COM3", "Riconnessione...", "COM3:9600,7,E,1"),
            Machine(MachineId("CNC-09"), "DMG MORI DMU 50", MachineProtocol.ETHERNET_FTP, HourlyCost(105.0), 0, MachineWorkerStatus.IDLE, "", "Pronto • 9s fa", "\\\\192.168.10.29\\dnc"),
            Machine(MachineId("CNC-10"), "MAZAK VCN-530C", MachineProtocol.ETHERNET_FTP, HourlyCost(88.0), 0, MachineWorkerStatus.TRANSFERRING, "34%", "O5920.nc → CNC", "\\\\192.168.10.30\\dnc"),
            Machine(MachineId("CNC-11"), "OKUMA GENOS M560-V", MachineProtocol.ETHERNET_FTP, HourlyCost(92.0), 0, MachineWorkerStatus.IDLE, "", "Pronto • 6s fa", "\\\\192.168.10.31\\dnc"),
            Machine(MachineId("CNC-12"), "FANUC ROBODRILL α-D21", MachineProtocol.PROFIBUS, HourlyCost(68.0), 0, MachineWorkerStatus.IDLE, "", "Pronto • 11s fa", "PROFIBUS-DP:12"),
        )
        val machineRepo = SqliteMachineRepository(db)
        machines.forEach { machineRepo.save(it) }

        // 3. Seed Products on CNC-01 (exact Stitch mockup rows 1-6) + sample on CNC-02/CNC-03
        val productRepo = SqliteProductRepository(db)
        val products = listOf(
            Product(ProductCode("COD-4410"), MachineId("CNC-01"), "Flangia supporto pompa idraulica AL7075", "AL7075 (140×95×42 mm)", 145.0, "Ciclo Principale", 3, "(OP10–OP30)", "O4410_OP10.nc", "Salvato 11/12", ProductBadgeStatus.EQUIPPED, photo4410Op10_1),
            Product(ProductCode("COD-3108"), MachineId("CNC-01"), "Perno flangiato acciaio 42CrMo4 temprato", "42CrMo4 Ø65×110 mm", 98.5, "Ciclo Principale", 2, "(OP10–OP20)", "O3108.nc", "Salvato 04/12", ProductBadgeStatus.NONE, photo3108),
            Product(ProductCode("COD-5920"), MachineId("CNC-01"), "Blocco distributore oleodinamico 4 vie", "C45 (160×120×80 mm)", 240.0, "Ciclo Principale", 4, "(OP10–OP40)", "O5920.nc", "Salvato 28/11", ProductBadgeStatus.MODIFIED_ON_CNC, photo5920, "Oggi 08:14"),
            Product(ProductCode("COD-1182"), MachineId("CNC-01"), "Staffa centraggio gruppo trasmissione", "AL6082 T6 (110×70×30 mm)", 64.0, "Ciclo Principale", 2, "(OP10–OP20)", "O1182.nc", "Salvato 22/11", ProductBadgeStatus.NONE, photo1182),
            Product(ProductCode("COD-7741"), MachineId("CNC-01"), "Boccola guida bronzo CuSn12", "CuSn12 Ø50×60 mm", 42.0, "Ciclo Principale", 1, "(OP10)", "O7741.nc", "Salvato 19/11", ProductBadgeStatus.NONE, photo7741),
            Product(ProductCode("COD-8025"), MachineId("CNC-01"), "Piastra base adattatore mandrino", "Fe510 (220×220×25 mm)", 115.0, "Ciclo Principale", 2, "(OP10–OP20)", "O8025.nc", "Salvato 14/11", ProductBadgeStatus.NONE, null),
            Product(ProductCode("COD-2044"), MachineId("CNC-02"), "Corpo valvola proporzionale AISI 316L", "AISI 316L (100×80×60 mm)", 180.0, "Ciclo Principale", 2, "(OP10–OP20)", "O2044_OP10.nc", "Salvato 10/12", ProductBadgeStatus.EQUIPPED, photo5920),
            Product(ProductCode("COD-6011"), MachineId("CNC-03"), "Mozzo ruota dentata 18NiCrMo5", "18NiCrMo5 Ø120×75 mm", 210.0, "Ciclo Principale", 3, "(OP10–OP30)", "O6011_OP10.nc", "Salvato 09/12", ProductBadgeStatus.EQUIPPED, photo3108),
        )
        products.forEach { productRepo.save(it) }

        // 4. Seed Setups for COD-4410 (exact OP10, OP20, OP30 from Stitch mockup)
        val setupRepo = SqliteSetupRepository(db)
        val op10Notes = """
            1. Pulire accuratamente le ganasce della morsa idraulica (125mm) e posizionare parallele rettificate H=32.00 mm.
            2. Appoggiare il grezzo AL7075 (140x95x42 mm) contro battuta fissa lato sinistro X-.
            3. Serrare morsa con coppia calibrata a 45 Nm (pressione idraulica 45 kN). Verificare assenza di gioco con martello in rame.
            4. Azzeramento tastatore Renishaw: X0/Y0 su spigolo fisso posteriore sinistro, Z0 su faccia superiore grezzo (+1.5 mm sovrametallo).
            5. Controllo refrigerante: verificare concentrazione emulsione 7-8% e orientamento ugelli su T04 prima dell'avvio ciclo.
        """.trimIndent()
        val op20Notes = """
            1. Capovolgere il pezzo e alloggiarlo sulle ganasce tenere tornite Ø95 mm previa pulizia con aria compressa.
            2. Verificare la planarità della battuta assiale tramite comparatore centesimale (tolleranza massima ±0.01 mm).
            3. Richiamare l'azzeramento G55 al centro della sede sgrossata in OP10 e confermare quota Z0 su piano lavorato.
            4. Eseguire il controllo della sede H7 con alesametro subito dopo il primo pezzo e registrare il valore in scheda.
        """.trimIndent()
        val op30Notes = """
            1. Montare il pezzo sulla squadra verticale a 90° utilizzando la spina di centraggio Ø16 H6 come riferimento angolare.
            2. Serrare la staffa superiore verificando con squadra di riscontro l'ortogonalità della faccia laterale.
            3. Eseguire maschiatura rigida M8×1.25 lubrificando con olio da taglio puro prima dell'imbocco.
            4. Verifica finale di tutte le filettature con tampone filettato P/NP prima dello scarico definitivo.
        """.trimIndent()

        val op10Gcode = """
            %
            O4410 (FLANGIA POMPA AL7075 - OP10)
            N10 G90 G54 G17 G40 G49 G80
            N20 T04 M06 (FRESA D16 4T CARBIDE)
            N30 S3200 M03
            N40 G00 X0.0 Y0.0 Z50.0
            N50 G43 H04 Z5.0 M08
            N60 G01 Z-12.5 F450
            N70 G41 D04 X24.0 Y18.0 F680
            N80 G01 X116.0 Y18.0
            N90 G03 X122.0 Y24.0 I0.0 J6.0
            N100 G01 X122.0 Y77.0
            N110 G40 G00 Z50.0 M09
            N120 M30
        """.trimIndent() + "\n"

        val op20Gcode = """
            %
            O4410 (FLANGIA POMPA AL7075 - OP20 FINITURA SEDI)
            N10 G90 G55 G17 G40 G49 G80
            N20 T08 M06 (ALESATORE D32 H7)
            N30 S1100 M03
            N40 G00 X70.0 Y47.5 Z30.0
            N50 G43 H08 Z5.0 M08
            N60 G85 Z-26.0 R2.0 F160
            N70 G80 G00 Z50.0 M09
            N80 M30
        """.trimIndent() + "\n"

        val op30Gcode = """
            %
            O4410 (FLANGIA POMPA AL7075 - OP30 FILETTATURA M8)
            N10 G90 G56 G17 G40 G49 G80
            N20 T15 M06 (MASCHIO RIGIDO M8x1.25)
            N30 S650 M29
            N40 G00 X35.0 Y20.0 Z30.0
            N50 G43 H15 Z5.0 M08
            N60 G84 Z-18.0 R3.0 F812.5
            N70 G80 G00 Z50.0 M09
            N80 M30
        """.trimIndent() + "\n"

        val op10Id = SetupId("COD-4410_OP10")
        val op20Id = SetupId("COD-4410_OP20")
        val op30Id = SetupId("COD-4410_OP30")

        setupRepo.saveSetup(Setup(op10Id, ProductCode("COD-4410"), MachineId("CNC-01"), "Ciclo Principale", "OP10", "G54", "Sgrossatura & foratura base", 25, "Istruzioni_OP10_AL7075.md", op10Notes, true, "O4410_OP10.nc", 4, Sha256Hash("a3f90000000000000000000000000000000000000000000000000000000081c2"), "11/12/2026 16:40", 4, 2, 1))
        setupRepo.saveSetup(Setup(op20Id, ProductCode("COD-4410"), MachineId("CNC-01"), "Ciclo Principale", "OP20", "G55", "Finitura sedi e smussi", 18, "Istruzioni_OP20_AL7075.md", op20Notes, true, "O4410_OP20.nc", 2, Sha256Hash("a3f90000000000000000000000000000000000000000000000000000000044b1"), "10/12/2026 14:20", 3, 3, 2))
        setupRepo.saveSetup(Setup(op30Id, ProductCode("COD-4410"), MachineId("CNC-03"), "Ciclo Principale", "OP30", "G56", "Filettatura laterale", 15, "Istruzioni_OP30_AL7075.md", op30Notes, true, "O4410_OP30.nc", 1, Sha256Hash("a3f90000000000000000000000000000000000000000000000000000000099e7"), "08/12/2026 09:15", 2, 2, 3))

        // Seed revisions in CAS Vault
        seedRevision(setupRepo, op10Id, "O4410_OP10.nc", 4, op10Gcode, "11/12/2026 16:40")
        seedRevision(setupRepo, op20Id, "O4410_OP20.nc", 2, op20Gcode, "10/12/2026 14:20")
        seedRevision(setupRepo, op30Id, "O4410_OP30.nc", 1, op30Gcode, "08/12/2026 09:15")

        // Seed photos for OP10 (4 photos), OP20 (3 photos), OP30 (2 photos)
        listOfNotNull(
            photo4410Op10_1?.let { SetupPhoto("ph_op10_1", op10Id, "OP10 • Vista Morsa & Parallele H=32mm", it, 1) },
            photo4410Op10_2?.let { SetupPhoto("ph_op10_2", op10Id, "OP10 • Appoggio Grezzo su Battuta X-", it, 2) },
            photo4410Op10_3?.let { SetupPhoto("ph_op10_3", op10Id, "OP10 • Vista 3/4 Staffaggio Completo", it, 3) },
            photo4410Op10_4?.let { SetupPhoto("ph_op10_4", op10Id, "OP10 • Profilo Laterale Sporgenza", it, 4) },
            photo4410Op20_1?.let { SetupPhoto("ph_op20_1", op20Id, "OP20 • Ganasce Tenere Tornite Ø95mm", it, 1) },
            photo4410Op10_2?.let { SetupPhoto("ph_op20_2", op20Id, "OP20 • Verifica Sede H7 con Alesametro", it, 2) },
            photo4410Op10_3?.let { SetupPhoto("ph_op20_3", op20Id, "OP20 • Controllo Smussi 45°", it, 3) },
            photo1182?.let { SetupPhoto("ph_op30_1", op30Id, "OP30 • Squadra Verticale 90° Spina Ø16", it, 1) },
            photo4410Op10_4?.let { SetupPhoto("ph_op30_2", op30Id, "OP30 • Verifica Filettatura M8x1.25", it, 2) },
        ).forEach { setupRepo.addPhoto(it) }

        // Seed setups for COD-3108 & COD-5920 so navigating into any product works cleanly
        val s3108 = SetupId("COD-3108_OP10")
        setupRepo.saveSetup(Setup(s3108, ProductCode("COD-3108"), MachineId("CNC-01"), "Ciclo Principale", "OP10", "G54", "Tornitura e foratura flangia", 22, "Istruzioni_OP10_3108.md", "1. Serrare su mandrino autocentrante 3 griffe.\n2. Verificare concentricità ±0.02 mm.", true, "O3108.nc", 2, Sha256Hash("a3f9000000000000000000000000000000000000000000000000000000003108"), "04/12/2026 11:05", 1, 1, 1))
        seedRevision(setupRepo, s3108, "O3108.nc", 2, "%\nO3108 (PERNO FLANGIATO 42CRMO4)\nN10 G90 G54\nN20 T02 M06\nN30 S1800 M03\nN40 M30\n", "04/12/2026 11:05")
        photo3108?.let { setupRepo.addPhoto(SetupPhoto("ph_3108_1", s3108, "OP10 • Perno flangiato 42CrMo4", it, 1)) }

        val s5920 = SetupId("COD-5920_OP10")
        setupRepo.saveSetup(Setup(s5920, ProductCode("COD-5920"), MachineId("CNC-01"), "Ciclo Principale", "OP10", "G54", "Spianatura e fori distributore 4 vie", 30, "Istruzioni_OP10_5920.md", "1. Posizionare blocco C45 su morsa idraulica.\n2. Eseguire foratura profonda condotti.", true, "O5920.nc", 3, Sha256Hash("a3f9000000000000000000000000000000000000000000000000000000005920"), "28/11/2026 15:30", 1, 2, 1))
        seedRevision(setupRepo, s5920, "O5920.nc", 3, "%\nO5920 (BLOCCO DISTRIBUTORE 4 VIE)\nN10 G90 G54\nN20 T04 M06\nN30 S2200 M03\nN40 M30\n", "28/11/2026 15:30")
        photo5920?.let { setupRepo.addPhoto(SetupPhoto("ph_5920_1", s5920, "OP10 • Blocco distributore 4 vie", it, 1)) }

        // 5. Seed Tooling (mod-tooling) — each tool with its own dedicated exploded diagram
        val toolRepo = SqliteToolingRepository(db)
        val tools = listOf(
            ToolItem("tool_mat_ut_0408", "MAT-UT-0408", "PAFANA-SYS-D-2525", "Stelo tornitura esterna System \"D\" — Pafana", ToolCategory.CUTTING, "2400 RPM / 0.22", ToolUsageStatus.AVAILABLE, "COD-3108 / OP20", "CNC-05 / T04", 2, explodedRef, "SYSTEM \"D\" PAFANA"),
            ToolItem("tool_mat_ut_0192", "MAT-UT-0192", "KURT-DX6-125", "Morsa idraulica 125mm — Kurt", ToolCategory.CLAMPING, "45 kN", ToolUsageStatus.AVAILABLE, "COD-4410 / OP10", "Tavola A1", 0, explodedKurtRef, "KURT DX6-125"),
            ToolItem("tool_mat_ut_0412", "MAT-UT-0412", "SANDVIK-R390-D50", "Corpo fresa spallamento D50 — Sandvik", ToolCategory.CUTTING, "3200 RPM / 0.18", ToolUsageStatus.AVAILABLE, "—", "Magazzino T08", 0, explodedSandvikRef, "SANDVIK R390-D50"),
            ToolItem("tool_mat_ut_0415", "MAT-UT-0415", "SCHUNK-HSK63", "Mandrino idraulico HSK-A63 — Schunk", ToolCategory.CLAMPING, "38 kN", ToolUsageStatus.IN_USE, "COD-4410 / OP10", "Magazzino T04", 0, explodedSchunkHskRef, "SCHUNK HSK-A63"),
            ToolItem("tool_mat_ut_0511", "MAT-UT-0511", "SCHUNK-KSC-160", "Morsa autocentrante 160mm — Schunk", ToolCategory.CLAMPING, "42 kN", ToolUsageStatus.MAINTENANCE, "COD-5022 / OP30", "Banco Manut. 2", 1, explodedSchunkKscRef, "SCHUNK KSC-160"),
            ToolItem("tool_mat_ut_0205", "MAT-UT-0205", "GUHRING-RT100-105", "Punta elicoidale D10.5 — Guhring", ToolCategory.CUTTING, "2800 RPM / 0.15", ToolUsageStatus.AVAILABLE, "—", "Magazzino T12", 0, explodedGuhringRef, "GUHRING RT100"),
            ToolItem("tool_mat_ut_0518", "MAT-UT-0518", "ISCAR-F45-D63", "Fresa a spianare D63 6T — Iscar", ToolCategory.CUTTING, "1800 RPM / 0.25", ToolUsageStatus.AVAILABLE, "—", "Magazzino T01", 0, explodedIscarRef, "ISCAR F45-D63"),
            ToolItem("tool_mat_ut_0524", "MAT-UT-0524", "DORMER-E500-M10", "Maschio M10x1.5 HSS-E — Dormer", ToolCategory.CUTTING, "950 RPM / 1.50", ToolUsageStatus.AVAILABLE, "—", "Magazzino T15", 0, explodedDormerRef, "DORMER E500"),
        )
        tools.forEach { toolRepo.saveTool(it) }
        toolRepo.saveSetupAssignments(op10Id, setOf("tool_mat_ut_0192", "tool_mat_ut_0408"))

        // 6. Seed Spare Parts (mod-spare-parts) — complete Pos. 1..N for all 8 tools
        val spareRepo = SqliteSparePartsRepository(db)
        val pafanaParts = listOf(
            SparePartItem("sp_paf_1", "tool_mat_ut_0408", 1, "PAF-HLD-2525", "Portautensile (Holder)", "Corpo", 85.0, 1, 3, 1),
            SparePartItem("sp_paf_2", "tool_mat_ut_0408", 2, "PAF-SHIM-1204", "Sottoplacchetta (Shim)", "Supporto", 9.5, 1, 14, 4),
            SparePartItem("sp_paf_3", "tool_mat_ut_0408", 3, "PAF-SCR-SH01", "Vite fissaggio sottoplacchetta", "Minuteria", 2.8, 1, 2, 6),
            SparePartItem("sp_paf_4", "tool_mat_ut_0408", 4, "PAF-CLM-D04", "Staffa di bloccaggio (Clamp)", "Bloccaggio", 14.0, 1, 8, 3),
            SparePartItem("sp_paf_5", "tool_mat_ut_0408", 5, "PAF-SCR-LK05", "Vite bloccaggio staffa", "Minuteria", 3.2, 1, 2, 6),
            SparePartItem("sp_paf_6", "tool_mat_ut_0408", 6, "PAF-SPR-006", "Molla richiamo staffa", "Minuteria", 1.9, 1, 18, 5),
            SparePartItem("sp_paf_7", "tool_mat_ut_0408", 7, "ISO-CNMG-120408", "Inserto da taglio (Cutting insert)", "Inserto", 11.4, 1, 38, 15),
        )
        pafanaParts.forEach { spareRepo.saveSparePart(it) }

        listOf(
            // Kurt DX6-125 (Pos. 1..3)
            SparePartItem("sp_kurt_1", "tool_mat_ut_0192", 1, "KRT-JAW-125F", "Ganascia fissa temprata 125mm", "Ganascia", 68.0, 1, 6, 2),
            SparePartItem("sp_kurt_2", "tool_mat_ut_0192", 2, "KRT-JAW-125M", "Ganascia mobile temprata 125mm", "Ganascia", 68.0, 1, 5, 2),
            SparePartItem("sp_kurt_3", "tool_mat_ut_0192", 3, "KRT-SEAL-KIT", "Kit guarnizioni pistone idraulico", "Tenuta", 34.0, 1, 4, 2),
            // Sandvik R390-D50 (Pos. 1..4)
            SparePartItem("sp_sand_1", "tool_mat_ut_0412", 1, "R390-050Q22-11M", "Corpo fresa spallamento D50", "Corpo", 310.0, 1, 2, 1),
            SparePartItem("sp_sand_2", "tool_mat_ut_0412", 2, "R390-11T308M", "Inserto metallo duro R390-11", "Inserto", 14.2, 5, 42, 20),
            SparePartItem("sp_sand_3", "tool_mat_ut_0412", 3, "5513-020-09", "Vite bloccaggio inserto Torx T15", "Minuteria", 3.5, 5, 18, 10),
            SparePartItem("sp_sand_4", "tool_mat_ut_0412", 4, "5680-049-01", "Chiave a bandiera Torx T15", "Chiave", 9.0, 1, 4, 2),
            // Schunk HSK-A63 (Pos. 1..3)
            SparePartItem("sp_hsk_1", "tool_mat_ut_0415", 1, "TENDO-HSK-A63", "Corpo mandrino idraulico HSK-A63", "Corpo", 480.0, 1, 3, 1),
            SparePartItem("sp_hsk_2", "tool_mat_ut_0415", 2, "GZB-S-20-16", "Bussola di riduzione Ø20→Ø16", "Bussola", 46.0, 1, 6, 2),
            SparePartItem("sp_hsk_3", "tool_mat_ut_0415", 3, "SCH-PR-M8", "Vite pressione laterale idraulica", "Minuteria", 12.0, 1, 5, 2),
            // Schunk KSC-160 (Pos. 1..2)
            SparePartItem("sp_schunk_1", "tool_mat_ut_0511", 1, "SCH-JAW-160", "Coppia ganasce autocentranti 160mm", "Ganascia", 112.0, 2, 1, 3),
            SparePartItem("sp_schunk_2", "tool_mat_ut_0511", 2, "SCH-SCR-M12", "Vite serraggio ganascia M12x30", "Minuteria", 4.5, 4, 16, 8),
            // Guhring RT100 D10.5 (Pos. 1..2)
            SparePartItem("sp_guhr_1", "tool_mat_ut_0205", 1, "GUH-5512-1050", "Punta elicoidale HM D10.5", "Utensile", 54.0, 1, 9, 3),
            SparePartItem("sp_guhr_2", "tool_mat_ut_0205", 2, "GUH-STOP-105", "Anello arresto profondità con grano", "Accessorio", 16.0, 1, 4, 2),
            // Iscar F45 D63 (Pos. 1..4)
            SparePartItem("sp_isc_1", "tool_mat_ut_0518", 1, "F45NM-D063-06", "Corpo fresa a spianare D63 6T", "Corpo", 295.0, 1, 2, 1),
            SparePartItem("sp_isc_2", "tool_mat_ut_0518", 2, "ONMU-0505AN", "Inserto ottagonale F45 8 taglienti", "Inserto", 12.8, 6, 36, 18),
            SparePartItem("sp_isc_3", "tool_mat_ut_0518", 3, "WEDGE-F45-05", "Cuneo di fissaggio inserto", "Bloccaggio", 15.0, 6, 12, 6),
            SparePartItem("sp_isc_4", "tool_mat_ut_0518", 4, "SR-M5X14-F45", "Vite di serraggio cuneo", "Minuteria", 2.9, 6, 20, 10),
            // Dormer E500 M10 (Pos. 1..2)
            SparePartItem("sp_dorm_1", "tool_mat_ut_0524", 1, "E500-M10X1.5", "Maschio elicoidale M10x1.5 HSS-E", "Utensile", 28.0, 1, 11, 4),
            SparePartItem("sp_dorm_2", "tool_mat_ut_0524", 2, "TAP-COL-M10", "Bussola portamaschio cambio rapido", "Bussola", 39.0, 1, 5, 2),
        ).forEach { spareRepo.saveSparePart(it) }

        // 7. Seed License Certificate & 8 Connected Device Leases (exact Stitch mockup)
        val modules = listOf(
            ModuleEntitlement("kernel-dnc", "Kernel DNC, Piazzamenti & Attrezzi", true),
            ModuleEntitlement("mod-spare-parts", "mod-spare-parts (Esploso & Ricambi)", true),
            ModuleEntitlement("mod-customers", "mod-customers (Clienti & Analisi Domanda)", true),
            ModuleEntitlement("mod-gcode-diff", "mod-gcode-diff", true),
            ModuleEntitlement("mod-barcode", "mod-barcode", true),
            ModuleEntitlement("mod-erp-bridge", "mod-erp-bridge (Non incluso nel piano)", false),
        )
        q.upsertCertificate(
            product_key = "PART-8K4M-9X2P-44LQ",
            status = LicenseStatus.ACTIVE.name,
            plan_name = "Piano Enterprise",
            signature_algorithm = "Ed25519 • v2.4",
            signature_verified = 1L,
            anti_rollback_clock_ok = 1L,
            expires_at_label = "31/12/2027",
            assigned_machines = 8L,
            max_machines = 15L,
            request_code = "REQ-WS01-994A",
            full_request_code = "REQ-WS01-994A-F21B-88C0",
            modules_json = json.encodeToString(modules),
            last_synced_label = "15/12/2026 11:20",
            last_verified_epoch_ms = System.currentTimeMillis(),
        )

        val leases = listOf(
            ConnectedDeviceLease("PC-CNC-01", MachineId("CNC-01"), "CNC-01 (DMG MORI CMX 1100 V)", "192.168.10.21", DeviceSyncStatus.ONLINE_LAN, "25/12/2026 — 13g rimanenti", 13),
            ConnectedDeviceLease("PC-CNC-02", MachineId("CNC-02"), "CNC-02 (HAAS VF-3YT)", "192.168.10.22", DeviceSyncStatus.ONLINE_LAN, "25/12/2026 — 13g rimanenti", 13),
            ConnectedDeviceLease("PC-CNC-03", MachineId("CNC-03"), "CNC-03 (MAZAK INTEGREX i-200)", "192.168.10.23", DeviceSyncStatus.ONLINE_LAN, "24/12/2026 — 12g rimanenti", 12),
            ConnectedDeviceLease("PC-CNC-04", MachineId("CNC-04"), "CNC-04 (OKK VM5 III)", "192.168.10.24", DeviceSyncStatus.ONLINE_LAN, "25/12/2026 — 13g rimanenti", 13),
            ConnectedDeviceLease("PC-CNC-05", MachineId("CNC-05"), "CNC-05 (MORI SEIKI NL2500)", "192.168.10.25", DeviceSyncStatus.OFFLINE_LEASE, "23/12/2026 — 11g rimanenti", 11),
            ConnectedDeviceLease("PC-CNC-06", MachineId("CNC-06"), "CNC-06 (DOOSAN DNM 5700)", "192.168.10.26", DeviceSyncStatus.ONLINE_LAN, "25/12/2026 — 13g rimanenti", 13),
            ConnectedDeviceLease("PC-CNC-07", MachineId("CNC-07"), "CNC-07 (HERMLE C 400)", "192.168.10.27", DeviceSyncStatus.ONLINE_LAN, "25/12/2026 — 13g rimanenti", 13),
            ConnectedDeviceLease("PC-CNC-08", MachineId("CNC-08"), "CNC-08 (INDEX G200)", "192.168.10.28", DeviceSyncStatus.OFFLINE_LEASE, "22/12/2026 — 10g rimanenti", 10),
        )
        leases.forEach {
            q.upsertDeviceLease(it.stationId, it.machineId.value, it.machineLabel, it.lanIp, it.syncStatus.name, it.leaseExpiresLabel, it.remainingDays.toLong())
        }

        // 8. Seed mod-customers (External Customers + Internal Production e.g. Grillo Cesena)
        val customerRepo = SqliteCustomerRepository(db)
        val customers = listOf(
            Customer("CLI-GRILLO", "Grillo S.p.A. (Produzione Interna)", "Cesena (FC)", "00142580405", CustomerType.INTERNAL),
            Customer("CLI-ROSSI", "Oleodinamica Rossi S.r.l.", "Modena (MO)", "02481930362", CustomerType.EXTERNAL),
            Customer("CLI-BERGAMO", "Meccanica Bergamasca S.p.A.", "Bergamo (BG)", "01849200164", CustomerType.EXTERNAL),
            Customer("CLI-BOLOGNA", "Bologna Fluid Power S.r.l.", "Bologna (BO)", "03194720378", CustomerType.EXTERNAL),
        )
        customers.forEach { customerRepo.saveCustomer(it) }

        customerRepo.saveProductRequest("CLI-ROSSI", ProductCode("COD-4410"), 145.0, "ROS-FL-4410", "Lotto standard trimestrale")
        customerRepo.saveProductRequest("CLI-BOLOGNA", ProductCode("COD-4410"), 142.0, "BFP-9921", "Fornitura serie pompe")
        customerRepo.saveProductRequest("CLI-GRILLO", ProductCode("COD-4410"), 0.0, "INT-4410", "Uso interno linea assemblaggio")
        customerRepo.saveProductRequest("CLI-ROSSI", ProductCode("COD-5920"), 240.0, "ROS-BL-5920", "Distributore 4 vie")
        customerRepo.saveProductRequest("CLI-BERGAMO", ProductCode("COD-5920"), 235.0, "MBG-5920-A", "Richiesta ricorrente")
        customerRepo.saveProductRequest("CLI-GRILLO", ProductCode("COD-3108"), 0.0, "INT-3108", "Produzione interna per macchine Grillo")
        customerRepo.saveProductRequest("CLI-BERGAMO", ProductCode("COD-1182"), 64.0, "MBG-1182", "")
        customerRepo.saveProductRequest("CLI-BOLOGNA", ProductCode("COD-7741"), 42.0, "BFP-7741", "")
        customerRepo.saveProductRequest("CLI-GRILLO", ProductCode("COD-7741"), 0.0, "INT-7741", "Scorta interna")
    }

    private suspend fun seedAsset(resourcePath: String, logicalVaultPath: String): StoredObjectRef? {
        val stream = resourceLoader(resourcePath) ?: return null
        return vault.putStream(stream.asSource().buffered(), RelativeVaultPath(logicalVaultPath))
    }

    private suspend fun seedRevision(
        setupRepo: SqliteSetupRepository,
        setupId: SetupId,
        fileName: String,
        revNumber: Int,
        content: String,
        updatedAtLabel: String,
    ) {
        val buf = Buffer().apply { writeString(content) }
        val ref = vault.putStream(buf, RelativeVaultPath("setups/${setupId.value}/programs/rev${revNumber}_$fileName"))
        setupRepo.saveRevision(
            PartProgramRevision(
                id = RevisionId("${setupId.value}_rev_$revNumber"),
                setupId = setupId,
                fileName = fileName,
                revisionNumber = revNumber,
                baseRevisionId = null,
                idempotencyKey = IdempotencyKey("seed-${setupId.value}-rev-$revNumber"),
                storageRef = ref,
                contentPreview = content,
                updatedAtLabel = updatedAtLabel,
                hasConflict = false,
            ),
        )
    }
}
