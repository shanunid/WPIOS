package com.mbios.line

import android.app.Application
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.channel.ModuleStateReceiver
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.repo.ControllerRepository
import com.mbios.line.data.root.LibsuRootBridge
import com.mbios.line.data.root.RootBridge
import com.mbios.line.data.storage.AppPrefsStore
import com.mbios.line.data.storage.BackupManager
import com.mbios.line.data.storage.ConfigStore
import com.mbios.line.data.storage.LockCredentialStore
import com.mbios.line.data.version.TargetVersionChecker
import com.mbios.line.xposed.LibxposedServiceBridge

class ControllerApp : Application() {
    lateinit var configStore: ConfigStore
        private set
    lateinit var prefsStore: AppPrefsStore
        private set
    lateinit var lockStore: LockCredentialStore
        private set
    lateinit var backupManager: BackupManager
        private set
    lateinit var rootBridge: RootBridge
        private set
    lateinit var versionChecker: TargetVersionChecker
        private set
    lateinit var repository: ControllerRepository
        private set

    @Volatile
    private var receiverRegistered = false

    @Volatile
    var cachedLanguageTag: String = "system"

    private val stateReceiver = ModuleStateReceiver()

    override fun onCreate() {
        super.onCreate()
        AppLog.init(filesDir)
        AppLog.loadHistory()
        AppLog.i(LogTag.UI, "controller initialized pkg=$packageName")

        configStore = ConfigStore(this)
        prefsStore = AppPrefsStore(this)
        lockStore = LockCredentialStore(this)
        backupManager = BackupManager(this)
        rootBridge = LibsuRootBridge()
        versionChecker = TargetVersionChecker(this)
        repository = ControllerRepository(this, configStore, prefsStore, rootBridge, versionChecker)

        LibxposedServiceBridge.register()
        registerStateReceiverIfNeeded()
    }

    fun registerStateReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter(ProviderContract.ACTION_MODULE_STATE)
        // Security: ModuleStateReceiver strictly drops replies unless correlationId matches an active UUID waiter.
        ContextCompat.registerReceiver(
            this,
            stateReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        receiverRegistered = true
    }
}
