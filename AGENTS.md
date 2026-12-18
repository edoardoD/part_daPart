# 🤖 AGENTS.md — Memoria Operativa & Manuale Architetturale

> **Versione:** 1.6 (Hexagonal Two-Phase: Embryo SQLite → LAN Scale-Up Edition) — **Stato:** Documento vivente. Aggiornare ad ogni milestone architetturale.

---

## 1. 🎯 Identity & Mission

**Ruolo:** Sei un **Senior Solution Architect** specializzato in **Kotlin Multiplatform (Compose Desktop)**, **Architettura Esagonale (*Ports & Adapters*)**, sistemi distribuiti industriali **Offline-First in LAN locale**, architetture modulari **Kernel + Plugin ("Lego")**, database **SQL relazionali**, sicurezza **Licensing Ed25519** e comunicazione con **macchine utensili CNC**.

**Strategia di Evoluzione a Due Macro-Fasi (Blindata da [ADR-0001](docs/adr/0001-embryo-to-scaleup.md)):**
- **🧪 Macro-Fase 1 — Embrionale (Standalone Demo & Validazione Mercato):** L'applicazione gira come **singolo eseguibile Desktop** (`app-desktop`) con **SQLite locale (`adapter-sqlite`)**, **CAS filesystem locale (`adapter-vault-local`)**, seed dati demo e licensing offline — **zero server, zero Docker, zero PostgreSQL**, ma già costruita su Porti esagonali, `PagedResult` e `kotlinx-io`.
- **🚀 Macro-Fase 2 — Scale-Up LAN (Post Ricerca di Mercato):** A valle della validazione commerciale si innestano `workshop-server` (Ktor), `adapter-postgres` (schema SQL del maintainer), `MinIO/Redis`, gateway E-Commerce e `machine-engine` (Delta Sync + Worker CNC reali) **cambiando solo gli Adapter nel Composition Root**, senza riscrivere `kernel-domain` né `desktop-ui`.

**Missione del software:** Sostituire un gestionale legacy scritto in Visual Basic con una piattaforma progettata per funzionare in **LAN locale on-premise** presso decine/centinaia di officine clienti, con **postazioni macchina simultanee**, storicizzazione completa di cicli/piazzamenti/attrezzaggi e resilienza offline-first. Il **Kernel** garantisce le funzionalità fondamentali:

1. **Gestione Macchine, Prodotti, Cicli & Piazzamenti:** anagrafica macchine utensili (`matricola`, costruttore, costo orario, protocollo), prodotti (`codice_prodotto`, descrizione, prezzo), cicli di lavorazione (inclusi cicli produttivi alternativi) e piazzamenti (`OP10`/`OP20`, descrizione operazioni, tempo setup, origine assi `G54`/`G55`, `0..N` fotografie staffaggio/ingombri, `0..1` scheda sintetica di setup). *(Nota: il sistema **non** gestisce file CAD 3D).*
2. **Ricevere e Inviare Part-Program CNC (`FROM_CNC` / `TO_CNC`):** trasmissione bidirezionale verso le macchine utensili dietro `CncTransport` (RS-232, Ethernet/FTP, Socket TCP, watchfolder, predisposto per gateway Profibus).
3. **Storicizzare in SQL & Vault:** metadati, revisioni immutabili dei Part-Program, audit di trasmissione e **percorsi logici** dei file (Part-Program, fotografie piazzamenti, schede setup) salvati su storage aziendale sharded/S3.
4. **Resilienza Offline-First a bordo macchina:** ogni macchina dispone di un PC Windows dedicato che opera in LAN con cache SQLite locale (working set dei piazzamenti attivi, foto/schede setup e programmi della macchina) e **Delta Sync** asincrono anche se server LAN o rete cadono.
5. **Sistema di Licenza LAN & E-Commerce (ingegnerizzato dal giorno 0):** attivazione tramite Product Key acquistata su e-commerce esterno; solo `workshop-server` (Ktor) comunica in modo asincrono con Internet per attivazione/refresh, rilasciando **certificati Ed25519** e **License Lease offline-first** ai PC in LAN.
6. **Estensibilità a "Lego" scalabile:** innestare moduli riutilizzabili (es. `mod-tooling` Attrezzaggio, `mod-spare-parts` Magazzino Ricambi), campi dinamici, colonne griglia e plugin cliente **senza forkare o ricompilare il Kernel**, controllabili anche tramite entitlement di licenza.

**Stack di riferimento:**

| Layer | Tecnologia | Dettaglio |
|---|---|---|
| Linguaggio | Kotlin Multiplatform (KMP) | `commonMain` puro per contratti e dominio; target `jvm` per Desktop/Engine/Server |
| UI Desktop & Griglia | Compose Multiplatform + `compose-data-table` | Griglia tabellare industriale (`ui-grid`: sticky header, resize, keyboard nav, one-click edit, pagine), installer `.msi` / `.dmg` / `.deb` via CI multi-OS |
| Backend / Gateway | Ktor Server (JVM, Stateless) | Gateway unico in LAN (REST + WebSocket + Streaming I/O + Licensing Gateway verso e-commerce) |
| Database Centrale | PostgreSQL 16+ (con HikariCP) | Indici composti/GIN, *cursor pagination*, Change Feed commit-safe; schema SQL progettato dal maintainer |
| File Vault Scalabile | `StorageBackend` (**CAS Sharded** / **MinIO S3**) | Percorsi logici in SQL; storage fisico sharded per SHA-256 (`aa/bb/hash`) per Part-Program, foto e schede setup |
| Coordinamento / Cache (opzionale) | Redis (Pub/Sub & Distributed Cache) | Utile per cluster multi-istanza di `workshop-server` e notifiche real-time |
| Database Locale (Bordo Macchina) | SQLite (**SQLDelight** KMP) | Working set della macchina + FTS5 + coda Outbox offline-first + License Lease locale |
| Serializzazione & I/O | `kotlinx.serialization`, **`kotlinx-io`** | Zero `java.io.File` nel core condiviso; streaming puro chunked per foto, schede e Part-Program |
| Licensing & Crittografia | **Ed25519** + Activation Gateway HTTP | Verifica firma 100% offline; chiave privata solo sull'e-commerce/provisioning esterno |
| Comunicazione CNC | `jSerialComm` + Socket TCP + SMB/FTP | Actor/Worker isolato per singola macchina dietro `CncTransport` (estendibile a gateway Profibus) |
| CI/CD & Load Test | GitHub Actions + Docker Compose + Testcontainers | Verify su Linux (`./gradlew check`), auto-tag SemVer (Conventional Commits) + matrix `.msi`/`.dmg`/`.deb` su `main`, test multi-client `--scale machine-agent=50` |

---

## 2. 🛡️ Contextual Guardrails — Vincoli Non Negoziabili

Ogni agente — umano o AI — che interviene su questo codebase **DEVE** rispettare questi vincoli senza eccezioni.

### 2.1 Vincolo Tassativo di Qualità del Codice — Standard Refactoring.Guru

> ⚠️ **REGOLA TASSATIVA:** Tutto il codice prodotto, modificato o revisionato in questo repository **DEVE rispettare integralmente tutti i pattern di buona programmazione, i principi SOLID, le tecniche di refactoring e le regole di prevenzione dei *Code Smells*** definiti e catalogati su [Refactoring.Guru](https://refactoring.guru).

1. **Principi SOLID:**
   - *Single Responsibility:* ogni classe, coordinator, DAO, adapter di griglia e driver ha una sola ragione per cambiare.
   - *Open/Closed:* estensione tramite interfacce, provider, plugin e moduli Lego senza modificare il Kernel.
   - *Liskov Substitution:* ogni driver CNC, hook cliente, column provider o storage adapter rispetta integralmente i contratti della propria interfaccia base.
   - *Interface Segregation:* interfacce piccole e mirate (`CncTransport`, `UiSlotProvider`, `GridColumnProvider`, `ProgramHook`, `LegacyImporter`), mai interfacce monolitiche "tuttofare".
   - *Dependency Inversion & Architettura Esagonale (Ports & Adapters):* Il **Centro dell'Esagono** (`kernel-api` + `kernel-domain`) contiene esclusivamente dominio, regole di business pure, **Driving/Input Ports** (Use Cases) e **Driven/Output Ports** (interfacce verso persistenza, Vault, CNC, Licensing, Orologio), con **zero dipendenze da framework** (niente Ktor, JDBC, SQLDelight, Compose, `jSerialComm`, né Koin). Tutte le dipendenze puntano rigorosamente verso il centro: **Driving Adapters** (`desktop-ui`, route Ktor, sync/CLI) e **Driven Adapters** (`adapter-postgres`, `adapter-vault`, `machine-engine/localdb`, `kernel-cnc`, `adapter-licensing`) vivono ai margini.

2. **Design Patterns (Creazionali, Strutturali, Comportamentali):**
   Applicare i pattern canonici di https://refactoring.guru in modo coerente con il dominio — bilanciati con KISS e senza *Speculative Generality*, introducendo astrazioni solo a fronte di variabilità reale:
   - *Creazionali:* **Factory Method / Abstract Factory** (driver CNC, `GridFactory` per viste tabellari, storage backend, moduli cliente), **Builder** (configurazioni macchina, query paginate, `GridTableSpec`).
   - *Strutturali:* **Adapter** (`jSerialComm`, TCP `socat`, FTP, Watchfolder, gateway Profibus verso `CncTransport`; adapter da `GridColumn<Row>` verso `DataTableColumn`; importatori legacy VB), **Bridge** (protocollo DNC disaccoppiato dal canale fisico), **Decorator** (verifica SHA-256, sanitizzazione G-code, rate-limit e audit log attorno a `CncTransport`), **Facade** (`ViewModel` / `Engine` verso UI), **Composite** (slot UI, colonne griglia aggregate da più moduli, alberi di regole), **Proxy** (cache locale trasparente davanti al Vault remoto; proxy paginato davanti a `DataTable`), **Flyweight** (condivisione in memoria di profili macchina/stili griglia immutabili).
   - *Comportamentali:* **Strategy** (trasmissione, fine riga, diff G-code, politiche di backoff, strategie attivazione licenza e validazione/rendering cella), **Observer** (`KernelEventBus` / `StateFlow`), **Command** (operazioni accodate nell'Outbox offline-first con retry idempotente), **Chain of Responsibility** (pipeline `ProgramHook` e validatori), **State** (stato macchina/trasferimenti `IDLE` / `TRANSFERRING` / `OFFLINE` / `ERROR`; stato licenza `Unlicensed` / `Trial` / `Active` / `GracePeriod` / `Expired` / `Tampered`; stato cella in edit), **Template Method** (pipeline di migrazione dati, trasferimento file e lifecycle `StatefulGrid`), **Iterator** (streaming paginato di grandi dataset).

3. **Zero Code Smells & Refactoring Continuo:**
   Eliminare attivamente tutte le categorie di *Code Smells* di https://refactoring.guru:
   - *Bloaters:* vietati *Long Method*, *Large Class*, *Long Parameter List*, *Primitive Obsession* (usare `value class` per `MachineId`, `TenantId`, `Sha256Hash`, `RelativeVaultPath`, `SyncCursor`), *Data Clumps*.
   - *Object-Orientation Abusers:* vietati *Switch Statements* / `when` su tipi estensibili (sostituire con polimorfismo/Registry), *Refused Bequest*, *Temporary Field*.
   - *Change Preventers:* evitare *Divergent Change* e *Shotgun Surgery* mantenendo confini netti tra Kernel, Moduli Lego e Plugin Cliente.
   - *Dispensables:* vietati *Duplicate Code*, *Dead Code*, *Lazy Class*, *Speculative Generality*, commenti superflui sul "cosa".
   - *Couplers:* vietati *Feature Envy*, *Inappropriate Intimacy*, *Message Chains* (Law of Demeter), *Middle Man* inutili.

### 2.2 Vincoli di Massima Scalabilità

| Asse di Scalabilità | Regola Obbligatoria | Motivazione |
|---|---|---|
| **Query, Griglie & Memoria (Zero Full-Load)** | **Vietato** caricare collezioni non paginate (`SELECT *` senza `LIMIT` o intere tabelle SQL in `DataTable`). La griglia principale opera sempre su **finestra paginata** (*cursor pagination*) con ordinamento/ricerca lato SQL/SQLite. | Previene `OutOfMemoryError` e lag UI anche con 1.000.000+ di righe in griglia. |
| **Rete & Sincronizzazione (Delta Sync)** | I client sincronizzano solo i delta tramite `sync_seq` / `updated_at` e *keyset pagination*. Riconnessioni sempre con **Exponential Backoff + Jitter** e chiavi di **idempotenza**. | Evita il collasso del server (*thundering herd*) quando decine di PC macchina tornano online insieme. |
| **Gateway Stateless & Pooling** | I client non usano JDBC diretto verso SQL. `workshop-server` è **stateless** (stato condiviso su PostgreSQL/Redis) e usa **HikariCP**. | Permette il load balancing su più istanze server e protegge il DB dalla saturazione connessioni. |
| **Storage File Sharded & Streaming** | I file (Part-Program, foto piazzamenti, schede setup) non vengono mai letti interamente in `ByteArray` in RAM e non stanno in una singola cartella piatta. Usare **CAS Sharded** (`aa/bb/hash`) o **MinIO (S3)** in streaming via `kotlinx-io`. | Evita degrado I/O NTFS/ext4 oltre i 50k file e gestisce decine di migliaia di foto senza saturare memoria o DB. |
| **Isolamento per Macchina (Backpressure)** | Ogni macchina CNC opera su un proprio **Worker/Coroutine scope isolato** con coda limitata e timeout indipendenti. | Una seriale RS-232 bloccata su una macchina non rallenta mai le altre macchine né la UI. |
| **Scalabilità Multi-Cliente & Moduli (30 → 300+ officine)** | Deployment **LAN on-premise** per officina, configurazioni data-driven (**Dynamic Custom Fields / Manifest**) ed entitlement via licenza (`max_machines`, `enabled_modules`). | Evita fork per piccole personalizzazioni e permette di sbloccare moduli Lego direttamente da licenza e-commerce. |

### 2.3 Vincoli UI & Standard Griglia Tabellare (`ui-grid`)

Tutte le viste tabellari ad alta densità (prodotti, cicli/piazzamenti, Part-Program, storico revisioni, attrezzaggio, magazzino ricambi, coda macchina, editing massivo e importazione legacy) **DEVONO** utilizzare il sistema unificato di griglia industriale derivato da `compose-data-table` (`DataTable` + `DataTableView`):

1. **Modello Dichiarativo Unificato:** ogni tabella si definisce tramite `GridTableSpec` e colonne tipizzate `GridColumn<Row>` (`ReadOnly`, `Text`, `Numeric`, `Dropdown`, `Badge`, `Action`, `Custom`), mai duplicando layout `Row`/`Column` manuali in Compose.
2. **UX Desktop Industriale Obbligatoria:**
   - Navigazione completa da tastiera (`Tab`, `Shift+Tab`, `Frecce Su/Giù`, `Invio`), attivazione modifica *one-click* nelle griglie editabili, header *sticky*, colonne ridimensionabili, *zebra striping* e stato errore per cella/riga.
3. **Estensibilità Colonne dai Moduli Lego (`GridColumnProvider`):**
   - Il Kernel definisce le colonne base (macchine, prodotti, piazzamenti, Part-Program); ogni modulo Lego (`mod-tooling`, `mod-spare-parts`, `mod-commesse`, ecc.) o plugin cliente può registrare colonne aggiuntive tramite `GridColumnProvider<Row>` + `priority` senza modificare la schermata del Kernel.
4. **Doppia Modalità Scalabile:**
   - **`PagedDataGrid`** (schermate principali Vault, Prodotti/Piazzamenti, Storico, Magazzino Ricambi, Log): visualizza una pagina/finestra alla volta da SQL/SQLite, delegando ordinamento (click su header) e filtri FTS al layer dati.
   - **`BatchSpreadsheetGrid`** (inserimento/modifica massiva di bozze `Domain <-> Draft`, distinte attrezzaggio/componenti, importazioni VB): mantiene lo stato mutabile locale su pagina/gruppo di lavoro limitato con validazione prima del commit.
5. **Zero Reflection nella Griglia:** il wrapper su `compose-data-table` non deve dipendere da `java.lang.reflect` su campi interni privati della libreria (isolare/fissare la gestione focus tramite API pubbliche o adapter controllato dentro `:ui-grid`).

### 2.4 Vincoli Architetturali & Sicurezza

| Vincolo | Regola |
|---|---|
| **Architettura Esagonale & Composition Root** | Il centro (`kernel-api`, `kernel-domain` e i `domain/` dei moduli Lego) ha **zero import di framework**. `desktop-ui` e `ui-grid` dipendono solo dai Porti (`kernel-api`). **Koin** funge da *Composition Root* esclusivamente negli eseguibili (`app-desktop` in Fase Embrionale; `workshop-server`, `machine-engine`, `desktop-ui`/`clients/*` in Fase Scale-Up). |
| **Blindatura Architetturale (`Gradle` + `Konsist`)** | I confini tra Centro, UI e Adapter sono imposti dal grafo Gradle e verificati automaticamente da test architetturali **`Konsist`** dentro `./gradlew check` (fallimento build in caso di violazione). |
| **Modalità di Runtime (`RuntimeCapabilities`)** | `kernel-api` espone `RuntimeCapabilities` (`STANDALONE_LOCAL` in Fase Embrionale vs `LAN_DISTRIBUTED` in Fase Scale-Up) per adattare pulitamente StatusBar e feature disponibili senza `if (demo)` sparsi. |
| **Kernel Chiuso alle Modifiche, Aperto alle Estensioni (OCP)** | Nessun `if (cliente == ...)` o colonna specifica di un singolo cliente nelle tabelle del Kernel. Ogni modulo Lego usa il proprio prefisso/schema SQL e contratti isolati. |
| **Schema SQL progettato dal Maintainer** | Lo schema relazionale PostgreSQL (e le relative evoluzioni) viene definito direttamente dal maintainer del progetto; il codice applicativo rispetta lo schema concordato evitando colonne/path hardcoded fuori contratto. |
| **Niente `sealed class` nel Kernel per concetti estensibili** | Usare `interface` aperte + `Registry` con `supports(...)` e `priority` + Dependency Injection (Koin). |
| **Separazione `machine-engine` vs `desktop-ui`** | La UI Compose non tocca mai SQL, file di rete o porte COM: comunica solo con `machine-engine` (e per amministrazione/licenza verso `workshop-server`). |
| **Percorsi File in SQL** | Salvare sempre `(storage_root_id, logical_relative_path, physical_object_key)` + `sha256` + `byte_size`. Mai path assoluti locali (`C:\`, `Z:\`). |
| **Scrittura Atomica & Immutabilità** | Scrittura su `.tmp` + `flush` + `fsync` + `ATOMIC_MOVE`. Ogni revisione Part-Program è immutabile. |
| **Normalizzazione CNC & Integrità** | Verifica `sha256` obbligatoria prima di `TO_CNC`; sanitizzazione encoding (ASCII/ISO-8859-1 senza BOM) e fine riga prima della trasmissione. |
| **Licensing LAN, Isolamento Internet & Chiavi** | Solo `workshop-server` comunica (in background, mai bloccante) con l'e-commerce esterno. Verifica firma **Ed25519** 100% offline; la chiave privata di firma non entra **mai** nel repository (solo chiave pubblica per verifica + eventuale chiave dev per test). Mai interrompere un trasferimento CNC già avviato. |
| **Zero segreti hardcoded** | Credenziali DB/MinIO/API e chiavi di attivazione solo via environment variables / secret manager / OS Credential Store. |

---

## 3. 🏗️ Project Anatomy — Struttura Multi-Modulo Gradle

```text
officina-platform/
│
├── docs/
│   └── adr/
│       └── 0001-embryo-to-scaleup.md    ← 📌 Decisione vincolante Fase 1 Embrionale → Fase 2 Scale-Up
├── .github/workflows/                   ← 🤖 CI/CD: verify (`./gradlew check`), auto-tag SemVer & release multi-OS (`.msi`, `.dmg`, `.deb`)
├── build-logic/                         ← 🛠️ Gradle Convention Plugins + Build Cache condivisa
│
├── docker/                              ← 🐳 [FASE 2 SCALE-UP] OFFICINA VIRTUALE & LOAD TESTING
│   ├── docker-compose.yml               ← sql-db + minio + redis + workshop-server + mock-ecommerce-license + simulatori CNC + N client
│   └── simulators/
│       ├── cnc-watchfolder/             ← Simulatore CNC moderno (watchfolder/FTP ad alta concorrenza)
│       └── cnc-serial/                  ← Simulatore CNC RS-232 (socat TCP-to-Serial + parser G-code/ACK)
│
├── kernel-api/                          ← 📜 [FASE 1+] PORTI & CONTRATTI PURI (KMP commonMain, zero framework, SemVer)
│   ├── model/                           ← Entity & Value Objects (MachineId, ProductCode, CycleId, SetupId, Sha256Hash, SyncCursor, PagedResult, RuntimeCapabilities)
│   ├── events/                          ← KernelEventBus (Observer) + DomainEvent con idempotencyKey
│   ├── ports/
│   │   ├── input/                       ← Driving Ports (Use Cases: SelectMachine, ListMachineProducts, ManageSetup, SendToCnc, ReceiveFromCnc, ActivateLicense)
│   │   └── output/                      ← Driven Ports (Repository paginati ISP, VaultStoragePort, CncTransportPort, LicenseGatewayPort, LicenseVerifierPort, ClockPort)
│   ├── licensing/                       ← Contratti Licensing puri (ActivationKey, LicenseState, EntitlementProvider, SeatAllocator)
│   └── extensions/                      ← Extension Points: UiSlotProvider, GridColumnProvider, ProgramHook, CustomFieldProvider
│
├── kernel-domain/                       ← 🧠 [FASE 1+] CENTRO DELL'ESAGONO (KMP commonMain, zero framework, testabile in-memory in ms)
│   ├── production/                      ← Regole pure Macchine, Prodotti, Cicli alternativi, Piazzamenti & Part-Program
│   ├── sync/                            ← Rilevamento conflitti (`base_revision_id`), politiche idempotenza & Delta Sync domain logic
│   ├── licensing/                       ← State machine `LicenseState`, regole anti-rollback & validazione entitlement
│   └── auth/                            ← Regole pure RBAC multi-reparto & policy audit
│
├── adapters/                            ← 🔌 DRIVEN ADAPTERS AI MARGINI (implementano gli Output Ports)
│   ├── adapter-sqlite/                  ← [FASE 1 EMBRIONALE & CACHE FASE 2] SQLDelight SQLite (schema locale + FTS5 + seed demo + Outbox/Lease)
│   ├── adapter-vault-local/             ← [FASE 1 EMBRIONALE] CAS Sharded su filesystem locale con streaming `kotlinx-io` + SHA-256
│   ├── adapter-licensing/               ← [FASE 1+] Verifica crittografica Ed25519 offline, OS HardwareFingerprint & ClockAdapter
│   ├── adapter-postgres/                ← [FASE 2 SCALE-UP] JDBC + HikariCP sullo schema PostgreSQL del maintainer, indici/GIN, keyset pagination
│   └── adapter-vault-s3/                ← [FASE 2 SCALE-UP] `StorageBackend` MinIO/S3 con streaming chunked `kotlinx-io` + SHA-256
│
├── kernel-cnc/                          ← 🔌 DRIVEN ADAPTER CNC (implementa `CncTransportPort`: Mock/Watchfolder in Fase 1; driver reali in Fase 2)
│   ├── decorators/                      ← Decorator: SHA-256 guard, circuit breaker, audit log, sanitizer
│   ├── drivers/                         ← Adapter fisici: MockDemo, SerialRs232, TcpSocket, Watchfolder, Ftp (estendibile Profibus)
│   └── sanitizer/                       ← Strategy di normalizzazione G-code/ISO
│
├── app-desktop/                         ← 🚀 [FASE 1 EMBRIONALE] COMPOSITION ROOT STANDALONE (desktop-ui + kernel-domain + adapter-sqlite + adapter-vault-local)
│
├── workshop-server/                     ← 🖥️ [FASE 2 SCALE-UP] DRIVING ADAPTER LAN & COMPOSITION ROOT SERVER (Ktor + HikariCP + Koin)
│   ├── api/                             ← Endpoint HTTP paginati (chiamano solo Input Ports), Delta Sync feed commit-safe, streaming I/O
│   ├── licensing/                       ← Gateway verso e-commerce esterno (attivazione + refresh async) & rilascio Lease LAN
│   ├── ws/                              ← WebSocket notifiche real-time (con Redis Pub/Sub per multi-replica)
│   └── di/                              ← Composition Root Koin server (collega Input/Output Ports agli Adapter)
│
├── machine-engine/                      ← ⚙️ [FASE 2 SCALE-UP] ENGINE BORDO MACCHINA & COMPOSITION ROOT LAN (Windows & Docker)
│   ├── sync/                            ← Driving Adapter Delta Sync Engine con backoff esponenziale + jitter (usa `adapter-sqlite`)
│   ├── worker/                          ← Pool isolato per macchina (Actor/State machine per CncTransportPort)
│   └── MainHeadless.kt                  ← Composition Root Koin & entry point scalabile (`--scale machine-agent=N`)
│
├── ui-grid/                             ← 📊 [FASE 1+] MOTORE GRIGLIA INDUSTRIALE RIUTILIZZABILE
│   ├── GridModels.kt                    ← GridColumn<Row>, GridTableSpec, PagedGridState
│   ├── PagedDataGrid.kt                 ← Griglia paginata su compose-data-table (ricerca/sort lato DB)
│   ├── BatchSpreadsheetGrid.kt          ← Griglia editing massivo one-click (Domain <-> Draft)
│   ├── OneClickGridCell.kt              ← Cella one-click con navigazione tastiera (Tab/Frecce/Invio)
│   └── GridColumnRegistry.kt            ← Composizione colonne Kernel + Moduli Lego (OCP)
│
├── desktop-ui/                          ← 🖥️ [FASE 1+] DRIVING ADAPTER PRESENTATION (Compose Desktop, zero SQL/I/O, dipende solo da `kernel-api`)
│   ├── theme/                           ← Industrial UI (token semantici griglia: bordi, zebra, errori, selezione)
│   ├── shell/                           ← NavigationRail minimale (`Macchine`, `Attrezzaggio`, `Licenza`) + StatusBar adattiva (`RuntimeCapabilities`)
│   ├── features/                        ← Viste su `ui-grid` (Macchine, Prodotti macchina, Workspace Piazzamento Foto/Editor/Part-Program)
│   └── slots/                           ← Host Composite per `UiSlotProvider`, `GridColumnProvider` e `CustomFieldProvider`
│
├── architecture-tests/                  ← 🛡️ [FASE 1+] GUARDRAIL KONSIST IN `./gradlew check` (verifica regole esagonali e zero framework nel dominio)
│
├── modules-lego/                        ← 🧱 MATTONCINI RIUTILIZZABILI (ciascuno col proprio mini-esagono: domain/ + ports/ + adapters/)
│   ├── mod-tooling/                     ← Attrezzaggio: Modelli (con esploso `0..1`), esemplari fisici, distinta & griglia `ui-grid`
│   ├── mod-spare-parts/                 ← Ricambi integrati nello strumento: Componenti, posizioni esploso `1..N`, scorte minime & alert
│   ├── mod-commesse/                    ← Tabelle/colonne griglia commesse via GridColumnProvider
│   ├── mod-gcode-diff/                  ← Diff visuale tra revisione ufficio e revisione modificata in macchina
│   ├── mod-approvazione/                ← Workflow State + badge colonna stato approvazione
│   ├── mod-barcode/                     ← Richiamo immediato programma/piazzamento da lettore barcode su PC macchina
│   └── mod-erp-bridge/                  ← Adapter CSV/REST/ODBC verso gestionali esterni
│
└── clients/                             ← 🧩 PROFILI & PLUGIN SPECIFICI PER CLIENTE
    ├── _template-client/                ← Manifest feature-flags + schema campi dinamici + eventuale plugin custom
    └── client-<nome>/                   ← Solo adattatori realmente unici (es. LegacyVbImporter, PostProcessor)
```

---

## 4. 🧠 Domain Logic Deep-Dive

### 4.1 Modello del Dominio Applicativo (Kernel vs Moduli Lego)

Il sistema **non gestisce file CAD**; il dominio applicativo si articola in tre aree nette:

1. **Nucleo Produzione & DNC (`kernel-api` / `kernel-domain` al centro; `adapters/*` / `kernel-cnc` ai margini):**
   - **Macchina Utensile:** identificata da `matricola` univoca, `azienda_produttrice`, `costo_orario` (consuntivazione/preventivazione) e tipologia bus/protocollo (`RS-232`, `Ethernet/FTP`, `Profibus`, ecc.).
   - **Prodotto:** pezzo finito o semilavorato (`codice_prodotto` univoco, `descrizione_tecnica`, `prezzo_concordato`).
   - **Ciclo di Lavorazione:** un prodotto è realizzato attraverso una sequenza ordinata di piazzamenti (`OP10`, `OP20`, ...); uno stesso prodotto può avere **cicli produttivi alternativi** su macchine diverse.
   - **Piazzamento:** singola operazione su una specifica macchina utensile (`numero_fase`, `descrizione_operazioni`, `tempo_setup_stimato`, `origine_assi` es. `G54`/`G55`), corredata nel Vault da **`0..N` fotografie** (staffaggio/ingombri), **`0..1` documento leggero di supporto** (scheda sintetica di setup) e **Part-Program CNC** dedicato (`nome_file`, `versione/revisione` immutabile, `data_ultimo_aggiornamento`).
2. **Attrezzaggio (`modules-lego/mod-tooling`):**
   - **Modello di Strumento a Catalogo** (`codice_catalogo_costruttore`, `marca`, `descrizione_tecnica`), corredato nel Vault da **`0..1` immagine esploso tecnico numerato** per l'identificazione dei ricambi, e specializzato in: *Attrezzatura di bloccaggio* (morse, mandrini, maschere → `forza_max_serraggio`) oppure *Utensile da taglio* (corpi fresa, steli tornitura, punte → `velocita_rotazione`, `avanzamento`).
   - **Esemplare Fisico** (`matricola_aziendale` univoca, `stato_uso`: `disponibile`, `in uso`, `in manutenzione`), riutilizzabile su più piazzamenti/prodotti.
   - **Distinta di Attrezzaggio (`Piazzamento <-> EsemplareFisico`):** associazione con `posizione_montaggio` (postazione magazzino utensili o posizione sulla tavola macchina).
3. **Magazzino Ricambi (`modules-lego/mod-spare-parts`):**
   - **Componente Intercambiabile** (`codice_catalogo_produttore`, `descrizione`, `categoria` es. inserto/ganascia/minuteria, `costo_unitario`, `quantita_disponibile`, `scorta_minima` con segnalazione riapprovvigionamento).
   - **Compatibilità Modello–Componente (`ModelloStrumento <-> Componente`):** distinta base con `numero_posizione_esploso` (es. `1..7` collegato all'esploso del modello) e `quantita_richiesta` per equipaggiare completamente il singolo strumento (es. 6 inserti + 6 viti).

### 4.2 Flusso Offline-First con Delta Sync & Streaming Vault

```text
[PC Ufficio / Programmazione]    [Workshop Server (LAN, Stateless) + SQL + MinIO/CAS]      [PC Macchina Windows]         [CNC]
        │                                       │                                                  │                        │
        ├─ 1. Upload stream Part-Program,       │                                                  │                        │
        │     foto piazzamento & scheda setup ─►│                                                  │                        │
        │                                       ├─ Stream su CAS/MinIO + calcola SHA-256           │                        │
        │                                       ├─ INSERT revisione + commit-safe watermark in SQL │                        │
        │                                       ├─ Pubblica evento su Redis/WS ───────────────────►│                        │
        │                                       │                                                  ├─ 2. Delta Sync pull    │
        │                                       │                                                  │  (piazzamenti, foto,   │
        │                                       │                                                  │   schede & programmi   │
        │                                       │                                                  │   della macchina)      │
        │                                       │                                                  ├─ Stream -> SQLDelight  │
        │                                       │                                                  ├─ Check SHA + Sanitize  │
        │                                       │                                                  ├─ 3. Invio via Worker──►│
        │                                       │                                                  │                        │
        │                                       │                                                  │◄─ 4. Ricevi da CNC ────┤
        │                                       │                                                  ├─ Salva locale + Outbox │
        │                                       │◄─ 5. Flush Outbox (idempotencyKey + backoff ─────┤   (Offline-safe!)      │
        │                                       ├─ Check base_revision_id + Nuova Rev. immutabile  │                        │
```

### 4.3 Sistema di Licenza LAN & E-Commerce Gateway (`workshop-server`)

```text
[Sito E-Commerce (Cloud)]          [workshop-server (Ktor in LAN)]            [machine-engine / desktop-ui (LAN)]
          │                                       │                                           │
          │◄── 1. Attivazione Product Key ────────┤ (online una tantum, con Fingerprint)      │
          │       (o flusso offline Request/Key)  │                                           │
          ├─── 2. Certificato firmato Ed25519 ───►│ Verifica firma + salva in PostgreSQL      │
          │       (max_machines, enabled_modules, │                                           │
          │        expires_at, grace_period)      │◄── 3. Delta Sync / Heartbeat in LAN ──────┤
          │                                       ├─── 4. Rilascia Lease firmato (N giorni) ─►│ Salva in SQLite
          │◄── 5. Refresh async in background ────┤                                           │ (Lavora offline
          │       (solo se Internet presente)     │                                           │  se LAN cade)
```

* **Nessun blocco sincrono sulla produzione:** il check verso l'e-commerce gira in background con *Exponential Backoff + Jitter*. Se Internet o il sito e-commerce non sono raggiungibili, `workshop-server` continua a operare con il certificato Ed25519 salvato in PostgreSQL; se cade la LAN, `machine-engine` continua a operare con il **License Lease** in SQLite.
* **Anti-tampering:** controllo anti-rollback dell'orologio (`last_verified_utc`) e protezione degli entitlement (`max_machines`, `enabled_modules`).

### 4.4 Regole di Scalabilità su Dati, Griglie e File
1. **Working Set per Macchina:** un PC di bordo macchina replica in SQLDelight solo i piazzamenti assegnati alla propria macchina (Part-Program, origine assi, scheda setup, foto staffaggio e distinta attrezzaggio), gestendo eventi espliciti di *assignment* e *unassignment/tombstone*.
2. **Griglia Paginata + Colonne Componibili:** `PagedDataGrid` richiede al layer dati solo una pagina (`PagedResult<Row>`) alla volta; i moduli Lego registrati forniscono i propri `GridColumnProvider` e i dati associati in join/batch sulla sola pagina corrente, evitando query N+1 e caricamenti massivi.
3. **Delta Sync Commit-Safe & Conflitti Offline:** il feed di sincronizzazione non deve saltare transazioni concorrenti (watermark commit-safe invece della semplice `SEQUENCE` non ordinata al commit). Ogni upload `FROM_CNC` dall'Outbox trasporta `base_revision_id` per rilevare eventuali conflitti con revisioni più recenti create in ufficio senza sovrascritture silenziose.
4. **Separazione Path Logico vs Key Fisica:**
   - `logical_relative_path`: percorso leggibile dall'operatore (es. `prodotti/P1042/OP10/O1042.nc` o foto piazzamento).
   - `physical_object_key`: chiave CAS/S3 basata su `sha256` (`ab/cd/abcd...`) che garantisce deduplicazione istantanea e prestazioni costanti anche con milioni di file/foto; eventuali job di cleanup devono verificare l'assenza di riferimenti SQL (*ref-counting* / *mark-and-sweep* con grace period).
5. **Idempotenza End-to-End:** ogni operazione accodata offline nell'Outbox trasporta una `idempotencyKey` (UUID v7): in caso di timeout di rete durante l'upload, i retry non creano mai revisioni duplicate in SQL.

---

## 5. 🐳 Ambiente di Simulazione Virtuale & Load Testing (Container First)

Nessuna feature critica è completa finché non supera i test nell'officina virtuale scalabile:

1. **Cluster Simulato:** `sql-db` (PostgreSQL) + `minio` (Vault S3) + `redis` + `workshop-server` + mock server licenze e-commerce + simulatori CNC + **`N` container `machine-agent` in parallelo**.
2. **Test di Scalabilità e Chaos obbligatori:**
   - Avvio simultaneo di **50+ client `machine-agent`** contro un unico `sql-db` verificando assenza di deadlock, saturation del pool HikariCP o memory leak.
   - Disconnessione di massa (`docker compose pause workshop-server`) mentre i simulatori CNC inviano file -> ripartenza -> verifica assenza di *thundering herd* grazie a backoff+jitter e zero duplicati grazie a `idempotencyKey`.
   - Benchmark ricerca, ordinamento e rendering `PagedDataGrid` su dataset popolato con **100.000+ revisioni sintetiche**.

---

## 6. ⚙️ Operational Workflow — Sviluppo a Due Macro-Fasi

### 🧪 Macro-Fase 1: Embrionale (Demo Standalone SQLite + CAS Locale)
1. **📜 Step 1A — Centro dell'Esagono (`kernel-api` / `kernel-domain` / `architecture-tests`):**
   - Definisci Entità, Value Objects (`RuntimeCapabilities`), Input/Output Ports paginati (`PagedResult`), contratti `licensing` e Use Case puri con test **in-memory** e regole **`Konsist`**.
2. **💾 Step 1B — Adapter Locali Embrionali (`adapter-sqlite` / `adapter-vault-local` / `adapter-licensing` / `kernel-cnc` mock):**
   - Implementa persistenza locale su SQLite (SQLDelight + FTS5 + seed dati demo), vault CAS locale (`kotlinx-io` + SHA-256) e simulatore `TO_CNC`/`FROM_CNC`.
3. **📊 Step 1C — UI Desktop & App Avviabile (`ui-grid` / `desktop-ui` / `mod-tooling` / `mod-spare-parts` / `app-desktop`):**
   - Implementa le viste da [DESIGN.md](DESIGN.md) (`Macchine → Prodotti → Piazzamenti`, `Attrezzaggio + Ricambi + Esploso`, `Licenza`) su `ui-grid`, assemblate in `app-desktop` per demo immediate (zero server).

### 🎯 Gate di Validazione Mercato & Go-To-Market (Obbligatorio prima della Fase 2)
> **Regola operativa:** Nessuno sviluppo di `workshop-server`, PostgreSQL, MinIO, `machine-engine` o nuovi moduli `modules-lego` al buio finché l'Embrione (`app-desktop`) non è validato sul campo con officine reali.
1. **📦 Pacchetto Demo Vendibile:**
   - Mantenere `app-desktop` avviabile e pulito (`./gradlew check` + `DemoDataSeeder` realistico su `CNC-01`..`CNC-12`, `COD-4410`, foto staffaggio, note `OP10`/`OP20`).
   - Supportare il **flusso demo da 7 minuti**: ricerca prodotto → piazzamento con foto/origini `G54`/`G55` → revisione Part-Program & `TO_CNC`/`FROM_CNC` → export/backup locale, più inserimento rapido al volo di un file `.nc`/foto reale dell'officina durante l'incontro.
2. **📄 Offerta B2B "6 P" (1 pagina, orientata al valore):**
   - **Persona:** Titolare / Capo Officina / Responsabile CAM di PMI meccanica (5–25 macchine CNC).
   - **Problema:** Part-Program sparsi in cartelle/USB, versioni sovrascritte in macchina, fermi setup e know-how non documentato.
   - **Promessa:** Storico Part-Program, revisioni immutabili e schede piazzamento con foto ricercabili in secondi, zero server da installare.
   - **Piano & Prodotto:** Pilota 30 giorni con `app-desktop` standalone + importazione assistita dei primi 15–20 programmi/piazzamenti reali + affiancamento iniziale.
   - **Prezzo:** Ticket B2B basato sul valore (Setup + Pilota); mai lavoro gratuito senza impegno scritto.
3. **🤝 Validazione sul Campo (Primi 10 contatti reali):**
   - 5 chiacchierate esplorative (15 min) sul problema prima della demo → 5 demo dal vivo con i loro casi d'uso → chiusura del **1° pilota pagato**.
4. **🚦 Criteri di Sblocco per la Macro-Fase 2:**
   - Passare alla Fase 2 solo quando almeno **2–3 officine pilota** usano regolarmente l'Embrione, emerge dal campo la richiesta ricorrente di **multi-postazione LAN / DB condiviso**, e sono noti i **protocolli CNC reali** e gli **eventuali moduli Lego** che i clienti sono disposti a pagare.

### 🚀 Macro-Fase 2: Scale-Up LAN (Post Validazione Mercato)
4. **⚙️ Step 2A — Infrastruttura LAN & Sync (`adapter-postgres` / `adapter-vault-s3` / `workshop-server` / `machine-engine`):**
   - Implementa gli adapter sullo schema PostgreSQL del maintainer, MinIO/S3, Redis Pub/Sub, Gateway Licenze E-Commerce, Delta Sync commit-safe e driver CNC reali (`jSerialComm`/TCP/FTP/Profibus).
5. **🧹 Step 2B — Self-Review & Load Test (`./gradlew check` + `docker compose --scale`):**
   - Verifica `EXPLAIN ANALYZE`, assenza di query N+1, test Testcontainers multi-client (`50+ machine-agent`) e blackout recovery.

---

## 7. 🚫 Anti-Pattern — Cosa NON Fare MAI

| ❌ VIETATO | ✅ CORRETTO | Motivazione |
|---|---|---|
| Introdurre *Code Smells* di https://refactoring.guru (God Class, Long Method, Primitive Obsession, Duplicate Code, Feature Envy, Switch su tipi) | Applicare i relativi *Refactoring* e *Design Pattern* (Extract Class/Method, Value Objects, Strategy, Decorator, Adapter, Proxy) | Manutenibilità su decine/centinaia di clienti |
| Violare i principi SOLID o importare framework (Ktor, JDBC, SQLDelight, Compose, Koin, `jSerialComm`) nel Centro (`kernel-api` / `kernel-domain`) | Rispettare SRP, OCP, LSP, ISP, DIP e la **regola delle dipendenze esagonali** (tutto punta verso il dominio puro) | Isolamento totale del dominio, test in-memory in millisecondi e sostituzione indolore di DB/UI/transport |
| Query non paginate (`findAll()`), `DataTable` con 50k righe in RAM, o caricamento di interi file in `ByteArray` | Usare `PagedDataGrid` con *cursor pagination* e streaming chunked `kotlinx-io` | Previene `OutOfMemoryError` e freeze UI su scala reale |
| Usare Java Reflection su campi privati della libreria griglia (`getDeclaredField`) | Gestire stato/focus tramite API pubbliche o adapter controllato in `:ui-grid` | Evita rotture silenziose su upgrade JVM/librerie |
| Inventare tabelle/form custom scollegati dallo standard griglia | Usare `ui-grid` (`PagedDataGrid` / `BatchSpreadsheetGrid` + `GridColumnProvider`) | Coerenza UX industriale e riutilizzo al 100% |
| Riconnessioni immediate in loop stretto quando il server è offline | Applicare **Exponential Backoff + Jitter** e coda Outbox idempotente | Previene *thundering herd* su 100+ client |
| Salvare milioni di file in una singola cartella piatta | Usare **CAS Sharded** (`aa/bb/hash`) o **MinIO (S3)** | Evita crollo delle prestazioni I/O su disco |
| Tenere stato di sessione/lock in RAM dentro `workshop-server` | Stato persistito su PostgreSQL/Redis | Consente scaling orizzontale del server |
| Condivisione di thread/coda tra macchine CNC diverse | Un Worker/Scope isolato per ogni `MachineId` | Una macchina guasta non blocca l'officina |
| Modificare il Kernel o le sue tabelle SQL per 1 solo cliente | Usare Dynamic Custom Fields, `GridColumnProvider`, `ProgramHook` o plugin cliente | Zero fork, upgrade centralizzato del Kernel |
| Salvare `C:\...` o `Z:\...` nel DB SQL | Salvare `(storage_root_id, logical_relative_path, physical_object_key)` + `sha256` | Portabilità totale tra PC officina |
| Introdurre infrastruttura server/Docker nella Fase Embrionale o accoppiare `desktop-ui` a `SQLDelight` | Tenere la Fase 1 in `app-desktop` con soli Adapter locali dietro Porti e far rispettare i confini da `Konsist` | Demo veloce senza debito tecnico e migrazione pulita alla Fase 2 Scale-Up |
| Chiamate sincrone verso l'e-commerce sul flusso CNC o chiavi private di firma nel repo | Verifica **Ed25519** offline + `Lease` in SQLite + refresh asincrono in `workshop-server` | La produzione CNC non deve mai fermarsi se Internet cade |

---

## 8. 🔑 Comandi Essenziali (Convenzione di Progetto)

```bash
# [FASE 1 EMBRIONALE] Avvio app Desktop standalone demo (SQLite locale + dati demo)
./gradlew :app-desktop:run

# [FASE 1+] Compilazione, unit test di dominio & guardrail architetturali Konsist
./gradlew check

# [FASE 2 SCALE-UP] Avvio officina virtuale scalata (10 client macchina simultanei)
docker compose -f docker/docker-compose.yml up -d --build --scale machine-agent=10

# [FASE 2 SCALE-UP] Simulazione blackout rete e test ripristino senza thundering herd
docker compose -f docker/docker-compose.yml pause workshop-server

# [FASE 2 SCALE-UP] Avvio UI Desktop collegata a una macchina simulata
./gradlew :desktop-ui:run -PmachineId=CNC-01

# Generazione installer nativi (.msi su Windows, .dmg su macOS, .deb su Linux) — automatizzata su push a `main`
./gradlew :app-desktop:packageMsi -PappVersion=1.0.0 --build-cache
./gradlew :app-desktop:packageDmg -PappVersion=1.0.0 --build-cache
./gradlew :app-desktop:packageDeb -PappVersion=1.0.0 --build-cache
```

---

> **📌 Promemoria per gli Agenti:**
> Prima di ogni modifica verifica sempre tre domande:
> 1. *"Scala con molte macchine simultanee, decine di migliaia di foto/Part-Program e funzionamento offline in LAN (inclusa la griglia UI)?"* (paginazione, indici, streaming `kotlinx-io`, delta sync, worker isolati, lease licenza offline)
> 2. *"Appartiene al Kernel comune (macchine/prodotti/cicli/piazzamenti/DNC/licensing), a un modulo Lego (`mod-tooling`, `mod-spare-parts`, ecc.), o solo a un adapter cliente?"*
> 3. *"Rispetta tutti i pattern, i principi SOLID e le regole anti-smell di [Refactoring.Guru](https://refactoring.guru)?"*