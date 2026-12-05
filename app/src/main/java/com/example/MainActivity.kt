package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.AuthenticatedUser
import com.example.auth.GoogleAuthManager
import com.example.auth.authStateFlow
import com.example.auth.toAuthenticatedUser
import com.example.automation.WebViewLifecycleManager
import com.example.ui.components.DockNavItem
import com.example.ui.components.FloatingDockNavigationBar
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.LicenseScreen
import com.example.ui.screens.RunnerScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.AppIcons
import com.example.ui.theme.AutoTaskTheme
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.ElectricVioletSoft
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MutedNebula
import com.example.ui.theme.SoftWhite
import com.example.ui.theme.SpaceDeepNavy
import com.example.ui.theme.SpacePureBlack
import com.example.ui.theme.SunsetOrange
import com.example.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

private const val GOOGLE_AUTH_GATE_ENABLED = false

private val LOCAL_OPEN_USER = AuthenticatedUser(
    uid = "local-open-user",
    email = "local@autotask.app",
    emailVerified = false,
    displayName = "AutoTask"
)

@VisibleForTesting
internal val testAuthUserOverride = MutableStateFlow<AuthenticatedUser?>(null)

private enum class AppTab(
    val labelRes: Int,
    val icon: ImageVector,
    val testTag: String
) {
    RUNNER(R.string.tab_runner, AppIcons.PlayCircle, "nav_tab_runner"),
    EXTENSIONS(R.string.tab_extensions, AppIcons.Extension, "nav_tab_extensions"),
    VAULT(R.string.tab_vault, AppIcons.Inventory2, "nav_tab_vault"),
    LICENSE(R.string.tab_license, AppIcons.VpnKey, "nav_tab_license"),
    ADMIN(R.string.tab_admin, AppIcons.Shield, "nav_tab_admin")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WebViewLifecycleManager.initGlobalDefaults()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            AutoTaskTheme(darkTheme = true) {
                AutoTaskAppNavigation()
            }
        }
    }
}

@Composable
private fun AutoTaskAppNavigation() {
    val testUser by testAuthUserOverride.collectAsStateWithLifecycle()
    if (!GOOGLE_AUTH_GATE_ENABLED) {
        val directUser = testUser ?: LOCAL_OPEN_USER
        key(directUser.uid) {
            AutoTaskShell(
                currentUser = directUser,
                onSignOut = {
                    if (testAuthUserOverride.value != null) {
                        testAuthUserOverride.value = null
                    }
                }
            )
        }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val authInstance = remember { runCatching { Firebase.auth }.getOrNull() }
    val firebaseUser by remember(authInstance) {
        authInstance?.authStateFlow() ?: flowOf(null)
    }.collectAsStateWithLifecycle(
        initialValue = authInstance?.currentUser?.toAuthenticatedUser()
    )
    var manualAuthUser by remember { mutableStateOf<AuthenticatedUser?>(null) }
    LaunchedEffect(firebaseUser) {
        if (firebaseUser == null && authInstance?.currentUser == null) {
            manualAuthUser = null
        } else if (firebaseUser != null) {
            manualAuthUser = firebaseUser
        }
    }
    val activeUser = testUser ?: firebaseUser ?: manualAuthUser

    if (activeUser == null || !activeUser.isSignedIn) {
        AuthScreen(
            onAuthSuccess = {
                manualAuthUser = authInstance?.currentUser?.toAuthenticatedUser()
            }
        )
    } else {
        key(activeUser.uid) {
            AutoTaskShell(
                currentUser = activeUser,
                onSignOut = {
                    manualAuthUser = null
                    if (testAuthUserOverride.value != null) {
                        testAuthUserOverride.value = null
                    } else {
                        GoogleAuthManager.signOut(
                            credentialManager = credentialManager,
                            scope = scope
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun AutoTaskShell(
    currentUser: AuthenticatedUser,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: MainViewModel = viewModel(
        key = currentUser.uid,
        factory = remember(currentUser.uid, currentUser.email, currentUser.emailVerified) {
            MainViewModel.provideFactory(context, currentUser)
        }
    )

    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val telegramConfig by viewModel.telegramConfig.collectAsStateWithLifecycle()
    val hasJoinedTelegram by viewModel.hasJoinedTelegramChannel.collectAsStateWithLifecycle()
    val activeTabIndex by viewModel.activeTabIndex.collectAsStateWithLifecycle()
    val tabStates by viewModel.tabStates.collectAsStateWithLifecycle()
    val tabWebViewEpochs by viewModel.tabWebViewEpochs.collectAsStateWithLifecycle()
    val savedPassword by viewModel.savedPassword.collectAsStateWithLifecycle()
    val selectedCountry by viewModel.selectedCountry.collectAsStateWithLifecycle()
    val savedAccounts by viewModel.savedAccounts.collectAsStateWithLifecycle()
    val extensions by viewModel.extensions.collectAsStateWithLifecycle()
    val extensionNotice by viewModel.extensionNotice.collectAsStateWithLifecycle()
    val isImportingExtension by viewModel.isImportingExtension.collectAsStateWithLifecycle()
    val licenseStatus by viewModel.licenseStatus.collectAsStateWithLifecycle()
    val generatedLicenseKey by viewModel.generatedLicenseKey.collectAsStateWithLifecycle()
    val licenseNotice by viewModel.licenseNotice.collectAsStateWithLifecycle()
    val issuedLicensesState by viewModel.issuedLicensesState.collectAsStateWithLifecycle()
    val mailProxyEnabled by viewModel.mailProxyEnabled.collectAsStateWithLifecycle()
    val activeProxyLabel by viewModel.activeProxyLabel.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(AppTab.RUNNER) }
    val runningTabCount = remember(tabStates) { tabStates.count { it.isRunning } }
    val activeExtensionCount = remember(extensions) { extensions.count { it.enabled } }
    val visibleTabs = remember {
        listOf(AppTab.RUNNER, AppTab.EXTENSIONS, AppTab.VAULT)
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == AppTab.LICENSE || selectedTab == AppTab.ADMIN) {
            selectedTab = AppTab.RUNNER
        }
    }

    // Never auto-exit app on Back press when automation, page loading, or Captcha solving is active
    BackHandler(enabled = selectedTab != AppTab.RUNNER || runningTabCount > 0) {
        if (selectedTab != AppTab.RUNNER) {
            selectedTab = AppTab.RUNNER
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            containerColor = SpacePureBlack,
            contentWindowInsets = if (useRail) {
                WindowInsets.systemBars.union(WindowInsets.displayCutout)
            } else {
                WindowInsets.statusBars.union(WindowInsets.displayCutout)
            },
            bottomBar = {
                if (!useRail) {
                    val dockItems = visibleTabs.map { tab ->
                        val label = stringResource(tab.labelRes)
                        val badgeText = when (tab) {
                            AppTab.RUNNER -> if (runningTabCount > 0) "$runningTabCount" else null
                            AppTab.EXTENSIONS -> if (activeExtensionCount > 0) "$activeExtensionCount" else null
                            AppTab.VAULT -> if (savedAccounts.isNotEmpty()) "${savedAccounts.size}" else null
                            AppTab.LICENSE -> if (licenseStatus.isValid) "OK" else "!"
                            AppTab.ADMIN -> null
                        }
                        val badgeColor = when (tab) {
                            AppTab.RUNNER -> EmeraldPrimary
                            AppTab.EXTENSIONS -> ElectricViolet
                            AppTab.VAULT -> SunsetOrange
                            AppTab.LICENSE -> if (licenseStatus.isValid) EmeraldBright else CrimsonError
                            AppTab.ADMIN -> ElectricViolet
                        }
                        DockNavItem(
                            id = tab.name,
                            label = label,
                            icon = tab.icon,
                            testTag = tab.testTag,
                            badgeText = badgeText,
                            badgeColor = badgeColor
                        )
                    }
                    FloatingDockNavigationBar(
                        items = dockItems,
                        selectedId = selectedTab.name,
                        onSelect = { selectedId ->
                            AppTab.entries.firstOrNull { it.name == selectedId }?.let {
                                selectedTab = it
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = SpaceDeepNavy
                    ) {
                        visibleTabs.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = SoftWhite,
                                    selectedTextColor = SoftWhite,
                                    indicatorColor = ElectricViolet.copy(alpha = 0.28f),
                                    unselectedIconColor = MutedNebula,
                                    unselectedTextColor = MutedNebula
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                // Keep RunnerScreen permanently mounted so WebViews never get destroyed when inspecting Vault
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    RunnerScreen(
                        tabStates = tabStates,
                        activeTabIndex = activeTabIndex,
                        tabWebViewEpochs = tabWebViewEpochs,
                        savedPassword = savedPassword,
                        selectedCountry = selectedCountry,
                        telegramConfig = telegramConfig,
                        hasJoinedTelegram = hasJoinedTelegram,
                        activeExtensionCount = activeExtensionCount,
                        isRunnerVisible = selectedTab == AppTab.RUNNER,
                        onOpenExtensions = { selectedTab = AppTab.EXTENSIONS },
                        onGridModeChanged = viewModel::setGridCompactMode,
                        onTelegramOpened = viewModel::markTelegramChannelJoined,
                        onSelectTab = viewModel::selectTab,
                        onAttachWebView = viewModel::attachWebView,
                        onDetachWebView = viewModel::detachWebView,
                        onPasswordChange = viewModel::updatePassword,
                        onCountryChange = viewModel::updateCountry,
                        onStartTab = viewModel::startTab,
                        onStopTab = viewModel::stopTab,
                        onStartAll = viewModel::startAllTabs,
                        onStopAll = viewModel::stopAllTabs,
                        onWipeTab = viewModel::wipeTabSession,
                        onClearTabLogs = viewModel::clearTabLogs,
                        licenseStatus = licenseStatus,
                        licenseNotice = licenseNotice,
                        mailProxyEnabled = mailProxyEnabled,
                        activeProxyLabel = activeProxyLabel,
                        onToggleMailProxy = viewModel::setMailProxyEnabled,
                        onOpenLicense = { selectedTab = AppTab.LICENSE },
                        onDismissLicenseNotice = viewModel::clearLicenseNotice
                    )

                    if (selectedTab == AppTab.EXTENSIONS) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(1f)
                        ) {
                            ExtensionsScreen(
                                extensions = extensions,
                                extensionManager = viewModel.extensionManager,
                                isImporting = isImportingExtension,
                                notice = extensionNotice,
                                onImportUri = viewModel::importExtension,
                                onInstallBundledHalper = viewModel::installBundledHalper,
                                onToggleExtension = viewModel::toggleExtension,
                                onRemoveExtension = viewModel::removeExtension,
                                onDismissNotice = viewModel::clearExtensionNotice
                            )
                        }
                    }

                    if (selectedTab == AppTab.VAULT) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(1f)
                        ) {
                            VaultScreen(
                                accounts = savedAccounts,
                                onClearAll = viewModel::clearSavedAccounts
                            )
                        }
                    }

                    if (selectedTab == AppTab.LICENSE) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(1f)
                        ) {
                            LicenseScreen(
                                currentUser = currentUser,
                                isAdmin = isAdmin,
                                licenseStatus = licenseStatus,
                                notice = licenseNotice,
                                onActivateKey = viewModel::activateLicenseKey,
                                onDeactivate = viewModel::deactivateLicense,
                                onDismissNotice = viewModel::clearLicenseNotice,
                                onSignOut = {
                                    viewModel.stopAllTabs()
                                    onSignOut()
                                },
                                onOpenAdminPanel = {
                                    if (isAdmin) {
                                        selectedTab = AppTab.ADMIN
                                    }
                                }
                            )
                        }
                    }

                    if (isAdmin && selectedTab == AppTab.ADMIN) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(1f)
                        ) {
                            AdminScreen(
                                currentUser = currentUser,
                                generatedKey = generatedLicenseKey,
                                notice = licenseNotice,
                                issuedLicensesState = issuedLicensesState,
                                telegramConfig = telegramConfig,
                                onGenerateKey = viewModel::generateLicenseKey,
                                onActivateKey = viewModel::activateLicenseKey,
                                onRevokeLicense = viewModel::revokeCloudLicense,
                                onDeleteLicense = viewModel::deleteCloudLicense,
                                onSaveTelegramConfig = viewModel::saveTelegramConfig,
                                onDismissNotice = viewModel::clearLicenseNotice,
                                onSignOut = {
                                    viewModel.stopAllTabs()
                                    onSignOut()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
