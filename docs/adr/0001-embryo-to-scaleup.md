# ADR-0001: Strategia Esagonale a Due Macro-Fasi (Embrionale SQLite → Scale-Up LAN)

- **Stato:** Accettato
- **Data:** 2026-12-15
- **Contesto:** Prima di investire nello stack distribuito completo (PostgreSQL, Ktor gateway, MinIO, Redis, Delta Sync e test `--scale`), il progetto deve poter essere avviato rapidamente come **prodotto desktop standalone** con **SQLite locale** per demo agli investitori e validazione di mercato, senza accumulare debito tecnico né dover riscrivere dominio o UI al momento dello scale-up.

---

## Decisione

Adottiamo un'evoluzione controllata in **due macro-fasi**, resa sicura a livello strutturale dall'**Architettura Esagonale (*Ports & Adapters*)**:

### Macro-Fase 1 — Embrionale (Standalone Demo & Validazione Mercato)
- **Obiettivo:** Applicazione Desktop eseguibile con doppio click (`app-desktop`, zero server esterni, zero Docker).
- **Centro dell'Esagono (`kernel-api`, `kernel-domain`, `modules-lego/*/domain`):**
  - 100% agnostico rispetto a database, rete e UI; implementa tutte le regole di business reali (`Macchine → Prodotti → Cicli/Piazzamenti → Foto/Descrizione/Part-Program`, `mod-tooling` + `mod-spare-parts` con esploso numerato, `LicenseState`).
- **Driven Adapters attivi in Fase 1:**
  - `adapters/adapter-sqlite` (SQLDelight): unico database locale sul PC, pre-popolato da un seeder demo deterministico.
  - `adapters/adapter-vault-local`: storage CAS sharded (`aa/bb/hash`) su filesystem locale tramite `kotlinx-io`.
  - `adapters/adapter-cnc-mock`: simulatore `TO_CNC` / `FROM_CNC` locale (o watchfolder) per mostrare i trasferimenti in demo.
  - `adapters/adapter-licensing`: verifica firma Ed25519 locale + supporto attivazione/demo standalone.
- **Driving Adapter & Composition Root:**
  - `desktop-ui` + `ui-grid` (dipendono **solo** da `kernel-api` / `RuntimeCapabilities`, mai da SQLDelight o I/O).
  - `app-desktop` funge da unico *Composition Root* Koin della Fase 1 e configura `RuntimeCapabilities.STANDALONE_LOCAL` (la StatusBar mostra modalità locale demo senza segnalare errori di server LAN mancante).
- **Esplicitamente fuori scope nella Fase 1:** `workshop-server` (Ktor), PostgreSQL/HikariCP, MinIO S3, Redis, `machine-engine` Delta Sync/Outbox, Docker load test.

### Macro-Fase 2 — Scale-Up LAN (Post Ricerca di Mercato)
- **Obiettivo:** Piattaforma multi-postazione in LAN on-premise ad alta scalabilità senza riscrivere dominio né UI.
- **Cosa si aggiunge senza toccare `kernel-domain` o `desktop-ui`:**
  - `adapters/adapter-postgres` sullo schema SQL progettato dal maintainer + `adapters/adapter-vault` (MinIO S3).
  - `workshop-server` (Ktor stateless gateway + WebSocket + Redis Pub/Sub + Activation/Refresh Gateway verso e-commerce).
  - `machine-engine` (Delta Sync commit-safe, Outbox idempotente, Worker isolati per CNC dietro `kernel-cnc`, License Lease locale in SQLite).
  - `RuntimeCapabilities.LAN_DISTRIBUTED` attivo nei Composition Root di rete.

---

## Meccanismi di Blindatura (Enforcement)

1. **Separazione Gradle a tempo di compilazione:**
   - `kernel-api` e `kernel-domain` **non** dichiarano dipendenze verso SQLDelight, Ktor, JDBC, Compose, Koin o `jSerialComm`.
   - `desktop-ui` e `ui-grid` **non** dipendono da `adapter-sqlite` né da `adapter-vault-local`: solo `app-desktop` (Composition Root) li collega.
2. **Test Architetturali Automatici (`Konsist`) in `./gradlew check`:**
   - Verificano ad ogni build l'assenza di import infrastrutturali nel Centro Esagonale, l'assenza di accessi SQL/file dentro `@Composable`, e l'uso di `PagedResult` nelle query pubbliche.
3. **Invarianti non negoziabili fin dalla Fase 1:**
   - Tutte le griglie (`ui-grid`) e i repository usano **cursor pagination** (`PagedResult<T>`), mai `findAll()` completi in memoria.
   - Tutti gli asset (foto piazzamenti, schede setup, esplosi strumenti, Part-Program) usano **`kotlinx-io` in streaming** e salvano in SQLite **solo percorsi logici + `physical_object_key` CAS + `sha256`**, mai path assoluti locali.
   - Le revisioni dei Part-Program trasportano già `base_revision_id` e `idempotencyKey`.
