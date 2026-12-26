package com.mbios.line

import android.app.Application
import com.mbios.line.automation.AutoReplyEngine
import com.mbios.line.automation.SchedulerRepository
import com.mbios.line.automation.security.AndroidKeystoreVaultCipher
import com.mbios.line.automation.security.CopiedWallpaperStore
import com.mbios.line.automation.security.FileVaultStorage
import com.mbios.line.automation.security.LockChallengeController
import com.mbios.line.automation.security.LockCredentialStore
import com.mbios.line.data.ipc.AckVerifier
import com.mbios.line.data.ipc.ConfigPublisher
import com.mbios.line.data.ipc.XposedServiceBridge
import com.mbios.line.data.log.DiagLogLevel
import com.mbios.line.data.log.RedactedLogStore
import com.mbios.line.data.root.RootBridge
import com.mbios.line.data.storage.ControllerPreferences
import com.mbios.line.themecatalog.FileThemeStorageBackend
import com.mbios.line.themecatalog.ThemeCatalogRepository
import java.io.File

class WpiosApp : Application() {
    lateinit var serviceBridge: XposedServiceBridge
        private set
    lateinit var ackVerifier: AckVerifier
        private set
    lateinit var configPublisher: ConfigPublisher
        private set
    lateinit var rootBridge: RootBridge
        private set
    lateinit var controllerPrefs: ControllerPreferences
        private set
    lateinit var logStore: RedactedLogStore
        private set
    lateinit var themeCatalog: ThemeCatalogRepository
        private set
    lateinit var vaultCipher: AndroidKeystoreVaultCipher
        private set
    lateinit var lockCredentialStore: LockCredentialStore
        private set
    lateinit var lockController: LockChallengeController
        private set
    lateinit var wallpaperStore: CopiedWallpaperStore
        private set
    lateinit var schedulerRepository: SchedulerRepository
        private set
    lateinit var autoReplyEngine: AutoReplyEngine
        private set

    override fun onCreate() {
        super.onCreate()
        controllerPrefs = ControllerPreferences(this)
        val uiPrefs = controllerPrefs.loadUiPrefs()
        logStore = RedactedLogStore()
        serviceBridge = XposedServiceBridge(
            appPackageName = packageName,
            packageManager = packageManager,
        )
        ackVerifier = AckVerifier()
        configPublisher = ConfigPublisher(
            serviceBridge = serviceBridge,
            ackVerifier = ackVerifier,
            prefsProvider = { getSharedPreferences(ControllerPreferences.PREFS_NAME, MODE_PRIVATE) },
        )
        rootBridge = RootBridge()
        themeCatalog = ThemeCatalogRepository(
            storage = FileThemeStorageBackend(File(noBackupFilesDir, "themes")),
            initialActiveThemeId = uiPrefs.activeThemeId,
        )
        vaultCipher = AndroidKeystoreVaultCipher()
        lockCredentialStore = LockCredentialStore(
            cipher = vaultCipher,
            storage = FileVaultStorage(File(noBackupFilesDir, "vault")),
        )
        lockController = LockChallengeController(credentialStore = lockCredentialStore)
        wallpaperStore = CopiedWallpaperStore(File(noBackupFilesDir, "wallpaper"))
        schedulerRepository = SchedulerRepository()
        autoReplyEngine = AutoReplyEngine()
        serviceBridge.register()
        logStore.record(
            level = DiagLogLevel.INFO,
            category = "lifecycle",
            message = "Controller initialized (${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME})",
        )
    }
}
