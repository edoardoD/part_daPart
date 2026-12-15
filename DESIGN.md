# 🎨 DESIGN.md — Officina Platform Design System & UI Blueprint

> **Target Platform:** Desktop Windows (`1440×900` / `1920×1080` & `1366×768` shop-floor PCs) — Compose Multiplatform + `:ui-grid` (`compose-data-table`)
> **Architecture Alignment:** [AGENTS.md](AGENTS.md) v1.4 (LAN-First, Kernel + Lego Modules, Offline-First, Ed25519 Licensing)
> **Purpose:** Single source of truth for design tokens, common graphic objects, and reusable UI components to be consumed by **Google Stitch** and implemented in `:ui-grid` + `:desktop-ui`.

---

## 1. Visual Direction & Ergonomic Principles

**Theme:** *Industrial Precision Daylight* — A crisp, high-contrast light interface engineered for CNC workshop environments under bright overhead LED/fluorescent lighting and variable-quality shop-floor monitors.

1. **Clarity over Decoration:** Sharp 1px structural dividers, tabular alignment, and high-contrast typography beat soft shadows or glassmorphism. Operators must read `G54`, `REV 004`, and `O1042.nc` at a glance from standing distance.
2. **Dual Input (Keyboard + Touch/Mouse):**
   - Office users navigate data grids rapidly with `Tab`, `Shift+Tab`, `Arrow Keys`, `Enter`, and one-click editing.
   - Machine-side operators use mouse/touchscreen with minimum `36px`–`40px` row heights and `40px` primary action targets (`Invia TO_CNC`, `Ricevi FROM_CNC`).
3. **Always-Visible Operational State:** Network/LAN sync status, local SQLite offline lease, CNC transfer queue, and license state are persistently surfaced in the bottom `WorkshopStatusBar` — never hidden in menus.
4. **Composable "Lego" Extensibility:** Every screen uses clear extension slots (`UiSlotProvider` for navigation/panels, `GridColumnProvider` for extra table columns) so modules like `mod-tooling`, `mod-spare-parts`, and `mod-commesse` blend seamlessly with Kernel views.
5. **No CAD 3D Viewports:** Setup documentation relies strictly on **photographs (`0..N`)**, **lightweight setup sheets (`0..1`)**, **G-code Part-Programs**, and **structured data tables**.
6. **Core Operator Journey (`Macchina (PagedDataGrid) → Prodotti (PagedDataGrid + Foto / Card Toggle) → Piazzamenti → Foto + Descrizione + Part-Program`):**
   - Upon opening the app, the home screen presents the workshop's **Machine Tools** in a fast, keyboard- and mouse-navigable **`PagedDataGrid`** (`↑`/`↓` to move rows, `Enter` to open the selected machine, `Ctrl+K` to filter instantly).
   - Selecting a machine displays the **historized Products** manufactured on that machine in a crisp **`PagedDataGrid`** (featuring a compact setup photo thumbnail column + cursor pagination + optional `ProductPreviewCard` toggle).
   - Opening a product drills down into its **historized Setups** (`OP10`, `OP20`, ...), where each setup combines a **Photo Viewer/Gallery**, a **Setup Description Text Editor**, and the **Part-Program G-code panel** (`TO_CNC` / `FROM_CNC` / revisions).

---

## 2. Design Tokens (Stitch & Compose Theme)

### 2.1 Color Palette (`LIGHT` Mode Primary)

| Token Name | Hex | Role & Usage |
|---|---|---|
| `primary` | `#0F4C81` | Precision Cobalt — Primary buttons (`Invia TO_CNC`, `Attiva Licenza`, `Salva`), active nav indicator, active keyboard cell focus border (`2px`) |
| `primaryHover` | `#0B3963` | Hover/pressed state for primary actions |
| `onPrimary` | `#FFFFFF` | Text/icons on primary buttons |
| `primaryContainer` | `#E6F0FA` | Selected grid row highlight, active NavigationRail item pill, focused banner background |
| `secondary` | `#334155` | Machined Slate — Secondary buttons (`Ricevi FROM_CNC`, `Esporta`), technical headers |
| `background` | `#F4F6F8` | Workshop Cool Gray — App shell canvas behind cards and grids |
| `surface` | `#FFFFFF` | Pure White — Cards, dialogs, table even rows, form fields |
| `surfaceSubtle` | `#F8FAFC` | Zebra odd rows in `PagedDataGrid` and `BatchSpreadsheetGrid`, side panel sections |
| `surfaceHeader` | `#EEF2F6` | Sticky grid column headers, toolbar strips, status bar background |
| `border` | `#CBD5E1` | Crisp `1px` grid cell dividers, card outlines, input borders |
| `borderStrong` | `#94A3B8` | Resize handles, active input borders, divider separators |
| `textPrimary` | `#0F172A` | Primary body text, cell values, titles |
| `textSecondary` | `#475569` | Column headers, field labels, metadata subtitles |
| `textMuted` | `#64748B` | Placeholders, timestamps, secondary hints |

### 2.2 Semantic Industrial Status Tokens

| State | Foreground | Background | Border | Domain Mapping |
|---|---|---|---|---|
| `statusSuccess` | `#15803D` | `#DCFCE7` | `#86EFAC` | Machine `IDLE`, Tool `Disponibile`, License `Active`, `SHA-256` Verified, LAN Online |
| `statusInfo` | `#0369A1` | `#E0F2FE` | `#7DD3FC` | Machine `TRANSFERRING`, Tool `In uso`, Delta Sync active, Batch cell dirty |
| `statusWarning` | `#B45309` | `#FEF3C7` | `#FCD34D` | Offline `Lease` mode, Stock `< scorta_minima` (*Riordino*), License `GracePeriod` / `Trial`, Tool `In manutenzione` |
| `statusDanger` | `#B91C1C` | `#FEE2E2` | `#FCA5A5` | Machine `ERROR` / `OFFLINE`, `CONFLICT` revisione `FROM_CNC`, Cell validation error, License `Expired` / `Tampered` |

### 2.3 Typography (`IBM_PLEX_SANS` + `JETBRAINS_MONO`)

* **Headline & UI Font:** `IBM Plex Sans` (clean industrial Swiss-style legibility, unambiguous `0`/`O` and `1`/`I`/`l`).
* **Body & Label Font:** `IBM Plex Sans`.
* **Technical / Code Monospace Font:** `JetBrains Mono` (mandatory for Part-Program filenames `O1042.nc`, G-code snippets, `G54`/`G55` work offsets, machine `matricola`, `codice_prodotto`, `SHA-256` digests, and license keys).
* **Numeric Rule:** All prices, hourly machine costs, setup times, and stock quantities **must** use `tabular-nums` right-aligned in grid cells.

| Level | Font | Size / Weight | Line Height | Usage |
|---|---|---|---|---|
| `headline-lg` | `IBM Plex Sans` | `22px` / `700` | `28px` | Screen titles (e.g. *Piazzamento OP10 — Staffaggio & Programma*) |
| `headline-sm` | `IBM Plex Sans` | `16px` / `600` | `22px` | Card & panel section headers |
| `body-md` | `IBM Plex Sans` | `13.5px` / `400` | `20px` | Grid cell text, operation descriptions |
| `label-md` | `IBM Plex Sans` | `12px` / `600` | `16px` | Sticky table column headers, form labels, badges |
| `mono-md` | `JetBrains Mono` | `13px` / `500` | `18px` | `O1042.nc`, `G54`, `REV 004`, `COD-4410`, `SHA-256` |
| `caption-xs` | `IBM Plex Sans` | `11.5px` / `500` | `16px` | StatusBar indicators, timestamps, pagination counters |

### 2.4 Shape, Elevation & Spacing

* **Roundness (`ROUND_FOUR`):**
  * `4px` on buttons, text inputs, grid cells, badges, dropdowns, and thumbnails.
  * `6px` on cards, side drawers, and modal dialogs.
  * `999px` (pill) **only** for compact live status dots/pills (e.g., `IDLE`, `LAN OK`).
* **Elevation:** Flat structural UI (`0dp` shadow on cards/tables with `1px solid #CBD5E1` border; `4dp`–`8dp` elevation only on modals, dropdown menus, and photo lightbox).
* **Spacing Scale:** `4px` (`xs`), `8px` (`sm`), `12px` (`md`), `16px` (`lg`), `24px` (`xl`).

---

## 3. Common Reusable Graphic Objects & Components

Google Stitch **must** reuse these exact named components consistently across all generated screens:

### 3.1 `WorkshopAppShell` (`:desktop-ui:shell`)
Persistent desktop frame wrapping every feature screen, designed with an **ultra-clean minimal left sidebar**:
- **Left `NavigationRail` (`196px` expanded / `64px` collapsed — max 3 core entries):**
  - `Macchine` *(Home: Parco Macchine → Prodotti Storicizzati → Piazzamenti & Part-Program)*
  - `Attrezzaggio` *(Strumenti in azienda → Griglia Ricambi collegata + Esploso del Pezzo)*
  - *Footer:* `Licenza` *(Stato Ed25519, Attivazione Product Key & Lease LAN)* + collapse toggle.
  *(Additional optional Lego module views surface dynamically only when explicitly enabled via `UiSlotProvider`, keeping the default navigation strictly clutter-free.)*
- **Top `ContextHeaderBar` (`52px` height, `#FFFFFF`, `1px` bottom border):**
  - Left: Active context title + active Machine selector pill (e.g., `CNC-01 • DMG MORI • Ethernet/FTP`).
  - Center: Global debounced **FTS5 Search Input** (`Cerca codice prodotto, O-program, matricola... [Ctrl+K]`).
  - Right: Primary contextual CTA button + Operator badge (`M. Rossi • Capo Officina`).
- **Bottom `WorkshopStatusBar` (`30px` height, `#EEF2F6`, `1px` top border):**
  - Left: `LanSyncIndicator` (`● LAN Connessa • Sync 12s fa` OR `▲ Offline • Lease locale 11g • 2 invii in Outbox`).
  - Center: `CncQueueIndicator` (`Coda Trasmissioni: 0 attive` or live progress bar).
  - Right: `LicenseStatusPill` (`Licenza Active: 8/10 Macchine` / `Grace Period: 4g` — clickable).

### 3.2 `PagedDataGrid` (`:ui-grid` — Read/Navigate/Sort Mode)
The standard tabular component for all primary lists (Machines, Products, Setups, Part-Programs, Revisions, Spare Parts, Logs):
- **Top Grid Toolbar:** Quick filter chips (e.g. *Solo questa macchina*, *Scorta sotto minimo*, *In conflitto*), column visibility button, and primary row action.
- **Sticky Header (`36px`):** `#EEF2F6` background, `12px` uppercase/semibold `#475569` labels, sort arrow indicators, vertical `1px` column resize dividers.
- **Rows (`38px`):** Zebra striping (`#FFFFFF` / `#F8FAFC`), `1px` cell borders, selected row `#E6F0FA` with `3px` left `#0F4C81` indicator, keyboard active cell with `2px solid #0F4C81` focus ring.
- **Lego Extension Columns (`GridColumnProvider`):** Extra columns injected by Lego modules (e.g., `[Approvazione]` badge, `[Utensili]` count badge, `[Commessa]` code) render inline with identical cell borders and alignment.
- **Bottom Cursor Pagination Footer (`40px`):** `Mostra 1–50` | Page size (`25 / 50 / 100`) | `← Precedente` / `Successiva →` (never `1..999` full-count page numbers).

### 3.3 `BatchSpreadsheetGrid` (`:ui-grid` — One-Click Bulk Edit Mode)
Used for mass editing (`Domain <-> Draft`), Tooling BOM mounting positions, Spare Parts compatibility quantities, and legacy imports:
- **One-Click Inline Cells:** Clicking or navigating with `Tab`/`Arrows`/`Enter` activates `Text`, `Numeric`, or `Dropdown` editors immediately inside the cell without opening a modal.
- **Cell State Indicators:**
  - *Modified (Dirty):* `#EFF6FF` cell tint + small `#0F4C81` corner marker.
  - *Validation Error:* `#FEE2E2` cell tint + `#B91C1C` border + inline error message bar.
- **Sticky Draft Action Bar:** Appears at bottom of grid when dirty (`"4 modifiche in bozza — [Annulla] [Valida & Salva]"`).

### 3.4 `MachineSummaryHeader` & `MachineWorkerRow` (`:kernel-cnc` + `:ui-grid`)
Used as a **high-density `PagedDataGrid` row on the home screen** (Machine Selection view) and as a compact summary header/drawer when inspecting a machine:
- **Home `PagedDataGrid` columns:** `Matricola` (`JetBrains Mono`, bold), `Costruttore & Modello`, `Protocollo` badge (`RS-232`, `Ethernet/FTP`, `Profibus`), `Costo Orario` (`€ 85,00/h`, `tabular-nums`), `Prodotti Storicizzati` (`42`), `Stato Worker` badge (`IDLE`, `TRANSFERRING`, `OFFLINE`, `ERROR`), `Coda / Ultimo Sync`, and quick action (`Apri Prodotti →` or press `Invio`).
- **Keyboard Navigation Hint Bar:** `↑ ↓ Seleziona macchina  •  Invio Apri prodotti  •  Ctrl+K Cerca  •  Tab Cambia colonna`.

### 3.5 `ProductGridRow` & `ProductPreviewCard` (Historized Machine Products)
Used in the **Machine Products View** right after selecting a machine, defaulting to **`PagedDataGrid`** (`:ui-grid`) for fast keyboard/mouse scanning with an optional **`ProductPreviewCard`** visual toggle:
- **Primary `PagedDataGrid` Columns:**
  - `Foto` (`48×36px`, `4px` radius thumbnail of the primary setup clamping photo, or crisp camera-off icon if `0` photos exist — no CAD 3D).
  - `Codice Prodotto` (`JetBrains Mono`, bold, e.g., `COD-4410`).
  - `Descrizione Tecnica` (single-line truncated with tooltip).
  - `Ciclo` (`Ciclo Principale` / `Ciclo Alt. B`).
  - `Piazzamenti` (`3 (OP10–OP30)`).
  - `Part-Program & Rev.` (`O4410_OP10.nc • REV 004`).
  - `Stato / Moduli Lego` (e.g., green `Attrezzato`, amber/red `⚠ Conflitto FROM_CNC` via `GridColumnProvider`).
  - `Azione` (`Apri Piazzamenti →` / `Invio ↵` on the keyboard-focused row).
- **Optional `ProductPreviewCard` Mode:** `16:10` thumbnail + monospace `codice_prodotto` + 2-line description + footer metadata strip.

### 3.6 `SetupWorkspacePanel` (Piazzamento Detail: Photos + Description Editor + Part-Program)
Structured workspace when a product is opened, showing the ordered setup timeline (`OP10`, `OP20`, ...) on the left/top and the active setup workspace in the main area:
- **Setup Header Strip:** Phase number badge (`OP10`), Axis Origin monospace badge (`G54`), Estimated Setup Time (`Setup: 25 min`), Machine assignment (`CNC-01`), Cycle selector (*Ciclo Principale* vs *Ciclo Alternativo*), and `SetupSheetCard` (`0..1` lightweight PDF/doc link).
- **1. `SetupPhotoGallery` (`0..N` photos):** Interactive thumbnail strip + large preview/zoom viewer for clamping & fixture photos (`+ Aggiungi Foto`, lightbox zoom, no CAD).
- **2. `SetupDescriptionEditor` (Rich/Structured Text Editor):** Readable and editable monospace/clean text area (`descrizione_operazioni`) for mounting notes, clamping sequence, zero-point instructions, and operator precautions, with explicit `Salva Descrizione` / dirty indicator.
- **3. `PartProgramEditorCard`:** Filename (`O1042.nc`), immutable revision badge (`REV 004`), last updated date, `SHA-256` checksum pill (`✓ a3f9...81c2`), optional `CONFLICT` alert banner (if offline `FROM_CNC` diverges), scrollable G-code line-numbered preview/editor (`JetBrains Mono`), and primary actions `Invia TO_CNC`, `Ricevi FROM_CNC`, `Storico Revisioni` / `Diff`.
- **4. Embedded `ToolingBomSection` (`mod-tooling` slot):** Collapsible or side panel listing physical tool instances (`matricola_aziendale`, `posizione_montaggio`) assigned to this setup.

### 3.7 `ToolingAndExplodedPartsView` (`mod-tooling` + `mod-spare-parts` Unified)
Unified master-detail workspace replacing any separate spare-parts warehouse view:
- **Top Half — Company Tools Grid (`PagedDataGrid` / `BatchSpreadsheetGrid`):**
  - Filter tabs: `Tutti gli Strumenti` | `Bloccaggio (Morse/Mandrini)` | `Utensili da Taglio` | `Con Ricambi Sotto Scorta`.
  - Columns: `Matricola` (`MAT-UT-0412`), `Cod. Catalogo` (`PAFANA-SYS-D-2525`), `Modello & Marca`, `Categoria`, `Parametri` (`45 kN` or `3200 RPM / 0,18`), `Stato Uso` (`Disponibile` / `In uso` / `Manutenzione`), `Posizione` (`Tavola A1` / `Mag. T04`), `Ricambi` (status badge `OK` or `⚠ 2 sotto scorta`).
- **Bottom Half (upon selecting any tool in the grid) — Split Detail (`58%` Left Grid / `42%` Right Exploded View):**
  - **Left — `ToolSparePartsGrid` (`BatchSpreadsheetGrid` / `PagedDataGrid`):** Lists all interchangeable components of the selected tool linked by exploded diagram position:
    `Pos. #` (`1..7`) | `Codice Ricambio` (monospace) | `Descrizione Componente` | `Categoria` | `Q.tà / Strumento` | `Disponibili` | `Scorta Min.` | `Stato` (`OK` / `⚠ Da riordinare`) | `Azioni` (*Modifica / Sostituisci / Carico-Scarico*).
  - **Right — `ToolExplodedDiagramCard`:** Crisp technical exploded-view diagram (`0..1` image per `ModelloStrumento` from Vault) with numbered callouts (`1..7`) matching the rows in the left grid, plus `Zoom` and `+ Carica / Sostituisci Esploso` buttons.

### 3.8 `LicenseEntitlementPanel` (`workshop-server/licensing`)
- **State Banner:** Clear status (`Active`, `Trial`, `GracePeriod`, `Expired`, `Tampered`) + expiration date + anti-rollback clock status.
- **Activation Box (Online + Offline Fallback):**
  - *Tab 1 — Attivazione Online (via `workshop-server` Ktor):* Product Key masked input (`PART-XXXX-XXXX-XXXX`) + `Attiva Licenza` + `Sincronizza ora con E-Commerce`.
  - *Tab 2 — Attivazione Offline (Air-Gapped):* Read-only `Request Code` / QR code + copy button, and `Carica Certificato .lic / Chiave Ed25519` paste/file zone.
- **Entitlement Grid:** `Max Macchine CNC` progress bar (`8 / 10 assegnate`), `Moduli Lego Abilitati` toggle/status chips (`mod-tooling`, `mod-spare-parts`, `mod-gcode-diff`, etc.), and a `PagedDataGrid` of connected `machine-engine` LAN devices with their current offline `License Lease` expiration.

---

## 4. Screen Mockup Plan (Google Stitch Roadmap)

When generating mockups in Google Stitch (`DESKTOP` device type, `1440×900`), generate these **5 core screens** in order, using the minimal 3-item left `NavigationRail` (`Macchine`, `Attrezzaggio`, `Licenza`) and reusing the components above:

1. **`01-machine-selector` — Selezione Macchina Utensile via Griglia (`PagedDataGrid` Home):**
   - `WorkshopAppShell` (showing `LAN Online` or `Offline Lease` + `LicenseStatusPill` in `WorkshopStatusBar`) + compact KPI/filter bar (`Tutte`, `IDLE`, `In Trasmissione`, `Offline`, filtro `Protocollo`) + full-width **`PagedDataGrid`** listing all CNC machines (`Matricola`, `Costruttore & Modello`, `Protocollo`, `Costo Orario`, `Prodotti Storicizzati`, `Stato Worker`, `Coda DNC`, `Azione`) with active keyboard row/cell highlight (`2px solid #0F4C81`), `↑↓` + `Invio` navigation bar, cursor pagination footer, and compact right/bottom quick-action preview of the highlighted machine.
2. **`02-machine-products-gallery` — Prodotti Storicizzati della Macchina (`PagedDataGrid` con Miniatura Foto):**
   - `ContextHeaderBar` locked onto the selected machine (`Macchine › CNC-01 • DMG MORI • Cambia Macchina`) + debounced `FTS5` search + view toggle (`[Vista Tabella Griglia]` active | `[Vista Card]`) + full-width **`PagedDataGrid`** showing a `48×36px` setup photo thumbnail column, `Codice Prodotto`, `Descrizione Tecnica`, `Ciclo`, `Piazzamenti`, `Part-Program & Rev`, Lego status columns (`Attrezzato` / `Conflitto FROM_CNC`), keyboard navigation (`↑↓` + `Invio`), and cursor pagination footer.
3. **`03-product-setups-workspace` — Piazzamenti del Prodotto: Foto, Editor Descrizione & Part-Program:**
   - Top breadcrumb (`CNC-01 › Prodotto COD-4410 › Piazzamenti`) + left/top ordered **Setup Selector** (`OP10`, `OP20`, `OP30` + Cycle selector for *Ciclo Principale* / *Ciclo Alternativo*) + main **`SetupWorkspacePanel`** containing:
     - **`SetupPhotoGallery`** (`0..N` clamping photos with large active photo viewer + thumbnail strip + `0..1` `SetupSheetCard`),
     - **`SetupDescriptionEditor`** (dedicated text editor panel for setup operations, `G54` origin, and setup time),
     - **`PartProgramEditorCard`** (line-numbered G-code viewer/editor `O1042.nc`, `REV 004`, `SHA-256`, `Invia TO_CNC` / `Ricevi FROM_CNC` / `Diff`),
     - Embedded **`ToolingBomSection`** (`mod-tooling` slot).
4. **`04-tooling-and-parts` — Attrezzaggio, Componenti di Ricambio & Esploso del Pezzo:**
   - Unified master-detail screen (`ToolingAndExplodedPartsView`):
     - Top: `PagedDataGrid` / `BatchSpreadsheetGrid` of company physical tools & models (bloccaggio/taglio, `matricola_aziendale`, `stato_uso`, `posizione_montaggio`, editable cells).
     - Bottom-Left: **Griglia Parti di Ricambio** of the selected tool (`Pos. # 1..7`, `Codice`, `Descrizione`, `Q.tà/Strumento`, `Disponibili`, `Scorta Min.`, `Stato`, inline edit/replace).
     - Bottom-Right: **Esploso Tecnico del Pezzo** (`1..7` numbered technical exploded-view diagram matching the grid rows, with `Zoom` & `Sostituisci Esploso`).
5. **`05-licensing-lan-admin` — Centro Licenze LAN & Dispositivi Connessi (`workshop-server`):**
   - `LicenseEntitlementPanel`: Product Key activation via `workshop-server` e-commerce gateway, air-gapped offline Request Code / `.lic` tab, `max_machines` & `enabled_modules` cards, and `PagedDataGrid` of LAN `machine-engine` nodes with their active Ed25519 offline Lease status.
