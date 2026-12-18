package it.officina.desktopui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.features.customers.CustomersAnalyticsScreen
import it.officina.desktopui.features.customers.CustomersHeader
import it.officina.desktopui.features.export.ArchiveExportDialog
import it.officina.desktopui.features.licensing.LicensingHeader
import it.officina.desktopui.features.licensing.LicensingScreen
import it.officina.desktopui.features.machines.MachineSelectorHeader
import it.officina.desktopui.features.machines.MachineSelectorScreen
import it.officina.desktopui.features.onboarding.FirstRunOnboardingDialog
import it.officina.desktopui.features.products.MachineProductsHeader
import it.officina.desktopui.features.products.MachineProductsScreen
import it.officina.desktopui.features.setups.ProductSetupsHeader
import it.officina.desktopui.features.setups.ProductSetupsScreen
import it.officina.desktopui.features.tooling.ToolingAndPartsScreen
import it.officina.desktopui.features.tooling.ToolingHeader
import it.officina.desktopui.shell.NavSection
import it.officina.desktopui.shell.WorkshopAppShell
import it.officina.desktopui.theme.LocalVaultImageCache
import it.officina.desktopui.theme.OfficinaColors
import it.officina.desktopui.theme.OfficinaTheme
import it.officina.desktopui.theme.VaultImageCache
import it.officina.kernel.api.licensing.LicenseStatus
import it.officina.kernel.api.model.Machine
import it.officina.kernel.api.model.Product
import it.officina.kernel.api.model.RuntimeCapabilities
import it.officina.kernel.api.ports.input.*
import it.officina.mod.customers.CustomerUseCases
import it.officina.mod.spareparts.SparePartsUseCases
import it.officina.mod.tooling.ToolingUseCases
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Dependency container passed from the Composition Root (`app-desktop`) into `desktop-ui`.
 * Depends strictly on Input Ports (Hexagonal Architecture).
 */
data class OfficinaAppPorts(
    val runtimeCapabilities: RuntimeCapabilities,
    val workspaceUseCases: WorkspaceEnvironmentUseCases,
    val machineUseCases: MachineUseCases,
    val productUseCases: ProductUseCases,
    val setupUseCases: SetupUseCases,
    val licenseUseCases: LicenseUseCases,
    val assetStreamUseCases: AssetStreamUseCases,
    val imagePickerUseCase: ImagePickerUseCase,
    val pdfExportUseCases: ProductPdfExportUseCases,
    val archiveExportUseCases: ArchiveExportUseCases,
    val directoryPickerUseCase: DirectoryPickerUseCase,
    val fileDialogUseCase: FileDialogUseCase,
    val clipboardUseCase: SystemClipboardUseCase,
    val systemFolderOpenerUseCase: SystemFolderOpenerUseCase,
    val cncDiscoveryUseCase: CncDiscoveryUseCase,
    val toolingUseCases: ToolingUseCases,
    val sparePartsUseCases: SparePartsUseCases,
    val customerUseCases: CustomerUseCases,
)

private sealed interface MachineRoute {
    data object MachineList : MachineRoute
    data class MachineProducts(val machine: Machine) : MachineRoute
    data class ProductSetups(val machine: Machine, val product: Product) : MachineRoute
}

@Composable
fun OfficinaApp(ports: OfficinaAppPorts) {
    val imageCache = remember(ports.assetStreamUseCases) { VaultImageCache(ports.assetStreamUseCases) }

    var activeSection by remember { mutableStateOf(NavSection.MACHINES) }
    var machineRoute by remember { mutableStateOf<MachineRoute>(MachineRoute.MachineList) }
    var backStack by remember { mutableStateOf<List<MachineRoute>>(emptyList()) }
    var forwardStack by remember { mutableStateOf<List<MachineRoute>>(emptyList()) }

    fun navigateToRoute(next: MachineRoute) {
        if (next == machineRoute) return
        backStack = backStack + machineRoute
        forwardStack = emptyList()
        machineRoute = next
    }

    fun goBack() {
        val prev = backStack.lastOrNull() ?: return
        backStack = backStack.dropLast(1)
        forwardStack = forwardStack + machineRoute
        machineRoute = prev
    }

    fun goForward() {
        val next = forwardStack.lastOrNull() ?: return
        forwardStack = forwardStack.dropLast(1)
        backStack = backStack + machineRoute
        machineRoute = next
    }

    // Shared header/search/dialog triggers
    var machineSearch by remember { mutableStateOf("") }
    var productSearch by remember { mutableStateOf("") }
    var toolingSearch by remember { mutableStateOf("") }
    var toolingBatchMode by remember { mutableStateOf(false) }
    var customersSearch by remember { mutableStateOf("") }
    var customersDirectoryTab by remember { mutableStateOf(false) }

    var showNewMachineDialog by remember { mutableStateOf(false) }
    var showSwitchMachineDialog by remember { mutableStateOf(false) }
    var showNewProductDialog by remember { mutableStateOf(false) }
    var showNewToolDialog by remember { mutableStateOf(false) }
    var showNewCustomerDialog by remember { mutableStateOf(false) }
    var showBackupExportDialog by remember { mutableStateOf(false) }
    val workshopProfile by ports.workspaceUseCases.profileFlow.collectAsState()
    val activeCncTransfers by ports.workspaceUseCases.activeCncTransfersFlow.collectAsState()
    var showOnboardingWizard by remember { mutableStateOf(!workshopProfile.onboardingCompleted) }
    val scope = rememberCoroutineScope()
    var openToCncTick by remember { mutableStateOf(0) }
    var openFromCncTick by remember { mutableStateOf(0) }
    var syncLicenseTick by remember { mutableStateOf(0) }

    var licenseStatus by remember { mutableStateOf(LicenseStatus.ACTIVE) }
    var assignedMachines by remember { mutableStateOf(0) }
    var maxMachines by remember { mutableStateOf(3) }
    var customersModuleEnabled by remember { mutableStateOf(true) }
    var sparePartsModuleEnabled by remember { mutableStateOf(true) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(workshopProfile.activeMode) {
        val cert = ports.licenseUseCases.getCertificate()
        licenseStatus = cert.status
        assignedMachines = cert.assignedMachines
        maxMachines = cert.maxMachines
        customersModuleEnabled = cert.modules.firstOrNull { it.moduleId == "mod-customers" }?.enabled == true
        sparePartsModuleEnabled = cert.modules.firstOrNull { it.moduleId == "mod-spare-parts" }?.enabled == true
        if (!customersModuleEnabled && activeSection == NavSection.CUSTOMERS) {
            activeSection = NavSection.MACHINES
        }
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(3200)
            toastMessage = null
        }
    }

    CompositionLocalProvider(LocalVaultImageCache provides imageCache) {
        OfficinaTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                WorkshopAppShell(
                    activeSection = activeSection,
                    runtimeCapabilities = ports.runtimeCapabilities,
                    workshopProfile = workshopProfile,
                    licenseStatus = licenseStatus,
                    assignedMachines = assignedMachines,
                    maxMachines = maxMachines,
                    activeCncTransfers = activeCncTransfers,
                    customersModuleEnabled = customersModuleEnabled,
                    onSelectSection = { section ->
                        activeSection = section
                        if (section == NavSection.MACHINES) {
                            machineRoute = MachineRoute.MachineList
                            backStack = emptyList()
                            forwardStack = emptyList()
                        }
                    },
                    onOpenBackupExport = { showBackupExportDialog = true },
                    onOpenEnvironmentWizard = { showOnboardingWizard = true },
                    onQuickSwitchMode = { targetMode ->
                        scope.launch {
                            ports.workspaceUseCases.switchMode(targetMode)
                        }
                    },
                    headerContent = {
                        when (activeSection) {
                            NavSection.MACHINES -> when (val route = machineRoute) {
                                is MachineRoute.MachineList -> MachineSelectorHeader(
                                    searchQuery = machineSearch,
                                    canGoBack = backStack.isNotEmpty(),
                                    canGoForward = forwardStack.isNotEmpty(),
                                    onBack = ::goBack,
                                    onForward = ::goForward,
                                    onSearchChange = { machineSearch = it },
                                    onNewMachineClick = { showNewMachineDialog = true },
                                )
                                is MachineRoute.MachineProducts -> MachineProductsHeader(
                                    machine = route.machine,
                                    machineUseCases = ports.machineUseCases,
                                    searchQuery = productSearch,
                                    canGoBack = backStack.isNotEmpty(),
                                    canGoForward = forwardStack.isNotEmpty(),
                                    onBack = ::goBack,
                                    onForward = ::goForward,
                                    onSearchChange = { productSearch = it },
                                    onBackToMachines = { navigateToRoute(MachineRoute.MachineList) },
                                    onMachineSelected = { nextMachine ->
                                        navigateToRoute(MachineRoute.MachineProducts(nextMachine))
                                    },
                                    onNewProductClick = { showNewProductDialog = true },
                                )
                                is MachineRoute.ProductSetups -> ProductSetupsHeader(
                                    machine = route.machine,
                                    product = route.product,
                                    canGoBack = backStack.isNotEmpty(),
                                    canGoForward = forwardStack.isNotEmpty(),
                                    onBack = ::goBack,
                                    onForward = ::goForward,
                                    onBackToMachines = { navigateToRoute(MachineRoute.MachineList) },
                                    onBackToProducts = { navigateToRoute(MachineRoute.MachineProducts(route.machine)) },
                                )
                            }
                            NavSection.TOOLING -> ToolingHeader(
                                searchQuery = toolingSearch,
                                onSearchChange = { toolingSearch = it },
                                batchMode = toolingBatchMode,
                                onToggleBatchMode = { toolingBatchMode = it },
                                sparePartsModuleEnabled = sparePartsModuleEnabled,
                                onNewToolClick = { showNewToolDialog = true },
                            )
                            NavSection.CUSTOMERS -> CustomersHeader(
                                searchQuery = customersSearch,
                                onSearchChange = { customersSearch = it },
                                showDirectoryTab = customersDirectoryTab,
                                onToggleTab = { customersDirectoryTab = it },
                                onNewCustomerClick = { showNewCustomerDialog = true },
                            )
                            NavSection.LICENSING -> LicensingHeader(
                                runtimeCapabilities = ports.runtimeCapabilities,
                                environmentMode = workshopProfile.activeMode,
                                onSyncEcommerceClick = { syncLicenseTick++ },
                            )
                        }
                    },
                    mainContent = {
                        when (activeSection) {
                            NavSection.MACHINES -> when (val route = machineRoute) {
                                is MachineRoute.MachineList -> MachineSelectorScreen(
                                    machineUseCases = ports.machineUseCases,
                                    cncDiscoveryUseCase = ports.cncDiscoveryUseCase,
                                    searchQuery = machineSearch,
                                    showNewMachineDialog = showNewMachineDialog,
                                    onRequestNewMachineDialog = { showNewMachineDialog = true },
                                    onDismissNewMachineDialog = { showNewMachineDialog = false },
                                    onOpenMachine = { machine ->
                                        productSearch = ""
                                        navigateToRoute(MachineRoute.MachineProducts(machine))
                                    },
                                    onToast = { toastMessage = it },
                                )
                                is MachineRoute.MachineProducts -> MachineProductsScreen(
                                    machine = route.machine,
                                    productUseCases = ports.productUseCases,
                                    searchQuery = productSearch,
                                    showNewProductDialog = showNewProductDialog,
                                    onDismissNewProduct = { showNewProductDialog = false },
                                    onOpenProduct = { product ->
                                        navigateToRoute(MachineRoute.ProductSetups(route.machine, product))
                                    },
                                    onToast = { toastMessage = it },
                                )
                                is MachineRoute.ProductSetups -> ProductSetupsScreen(
                                    machine = route.machine,
                                    product = route.product,
                                    companyName = workshopProfile.companyName,
                                    setupUseCases = ports.setupUseCases,
                                    toolingUseCases = ports.toolingUseCases,
                                    sparePartsUseCases = ports.sparePartsUseCases,
                                    imagePickerUseCase = ports.imagePickerUseCase,
                                    pdfExportUseCases = ports.pdfExportUseCases,
                                    fileDialogUseCase = ports.fileDialogUseCase,
                                    systemFolderOpenerUseCase = ports.systemFolderOpenerUseCase,
                                    sparePartsModuleEnabled = sparePartsModuleEnabled,
                                    externalOpenToCncTick = openToCncTick,
                                    externalOpenFromCncTick = openFromCncTick,
                                    onToast = { toastMessage = it },
                                )
                            }
                            NavSection.TOOLING -> ToolingAndPartsScreen(
                                toolingUseCases = ports.toolingUseCases,
                                sparePartsUseCases = ports.sparePartsUseCases,
                                imagePickerUseCase = ports.imagePickerUseCase,
                                clipboardUseCase = ports.clipboardUseCase,
                                searchQuery = toolingSearch,
                                batchMode = toolingBatchMode,
                                sparePartsModuleEnabled = sparePartsModuleEnabled,
                                showNewToolDialog = showNewToolDialog,
                                onDismissNewToolDialog = { showNewToolDialog = false },
                                onToast = { toastMessage = it },
                            )
                            NavSection.CUSTOMERS -> CustomersAnalyticsScreen(
                                customerUseCases = ports.customerUseCases,
                                searchQuery = customersSearch,
                                showDirectoryTab = customersDirectoryTab,
                                showNewCustomerDialog = showNewCustomerDialog,
                                onDismissNewCustomerDialog = { showNewCustomerDialog = false },
                                onToast = { toastMessage = it },
                            )
                            NavSection.LICENSING -> LicensingScreen(
                                licenseUseCases = ports.licenseUseCases,
                                runtimeCapabilities = ports.runtimeCapabilities,
                                environmentMode = workshopProfile.activeMode,
                                fileDialogUseCase = ports.fileDialogUseCase,
                                clipboardUseCase = ports.clipboardUseCase,
                                syncTriggerTick = syncLicenseTick,
                                onCertificateUpdated = {
                                    licenseStatus = it.status
                                    assignedMachines = it.assignedMachines
                                    maxMachines = it.maxMachines
                                    customersModuleEnabled = it.modules.firstOrNull { m -> m.moduleId == "mod-customers" }?.enabled == true
                                    sparePartsModuleEnabled = it.modules.firstOrNull { m -> m.moduleId == "mod-spare-parts" }?.enabled == true
                                },
                                onToast = { toastMessage = it },
                            )
                        }
                    },
                )

                if (showOnboardingWizard || !workshopProfile.onboardingCompleted) {
                    FirstRunOnboardingDialog(
                        profile = workshopProfile,
                        workspaceUseCases = ports.workspaceUseCases,
                        machineUseCases = ports.machineUseCases,
                        cncDiscoveryUseCase = ports.cncDiscoveryUseCase,
                        directoryPickerUseCase = ports.directoryPickerUseCase,
                        canDismiss = workshopProfile.onboardingCompleted,
                        onDismiss = { showOnboardingWizard = false },
                        onCompleted = { msg ->
                            showOnboardingWizard = false
                            toastMessage = msg
                        },
                    )
                }

                if (showBackupExportDialog) {
                    ArchiveExportDialog(
                        machineUseCases = ports.machineUseCases,
                        archiveExportUseCases = ports.archiveExportUseCases,
                        workspaceUseCases = ports.workspaceUseCases,
                        directoryPickerUseCase = ports.directoryPickerUseCase,
                        systemFolderOpenerUseCase = ports.systemFolderOpenerUseCase,
                        onDismiss = { showBackupExportDialog = false },
                        onToast = { toastMessage = it },
                    )
                }

                // Toast Notification Overlay
                toastMessage?.let { msg ->
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 20.dp, bottom = 42.dp)
                            .shadow(8.dp, RoundedCornerShape(8.dp))
                            .clip(RoundedCornerShape(8.dp))
                            .background(OfficinaColors.PrimaryDark)
                            .border(1.dp, OfficinaColors.Primary, RoundedCornerShape(8.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Color(0xFF86EFAC), modifier = Modifier.size(16.dp))
                        Text(msg, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    }
                }
            }
        }
    }
}
