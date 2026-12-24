package com.mbios.line

import android.os.Bundle
import android.os.RemoteException
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.channel.ActiveChannel
import com.mbios.line.data.channel.ModuleChannelClient
import com.mbios.line.data.channel.ProviderGateway
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProviderContractTest {
    @Before
    fun setUp() {
        AppLog.configureForTest(directory = null, minimumLevel = LogLevel.VERBOSE)
    }

    @Test
    fun securityExceptionLogsChannelProviderSecurityAndSwitchesToFallback() {
        val client = ModuleChannelClient(
            gateway = object : ProviderGateway {
                override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
                    throw SecurityException("Signature mismatch")
                }
            },
        )
        val outcome = client.sendConfig("""{"schemaVersion":3}""", "corr-1", rootOptedIn = false)
        assertFalse(outcome.ok)
        assertEquals(ErrorCodes.CHANNEL_PROVIDER_SECURITY, outcome.errorCode)
        assertEquals(ActiveChannel.FALLBACK_FILE, client.currentChannel())
        assertTrue(AppLog.snapshot().any { it.code == ErrorCodes.CHANNEL_PROVIDER_SECURITY })
    }

    @Test
    fun remoteExceptionMapsToChannelProviderRemote() {
        val client = ModuleChannelClient(
            gateway = object : ProviderGateway {
                override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
                    throw RemoteException("DeadObject")
                }
            },
        )
        val outcome = client.invokeSingleAttempt(ProviderContract.METHOD_GET_SCHEMA_VERSION, null, null, "corr-2")
        assertFalse(outcome.ok)
        assertEquals(ErrorCodes.CHANNEL_PROVIDER_REMOTE, outcome.errorCode)
        assertTrue(AppLog.snapshot().any { it.code == ErrorCodes.CHANNEL_PROVIDER_REMOTE })
    }

    @Test
    fun nullBundleMapsToChannelProviderNull() {
        val client = ModuleChannelClient(
            gateway = object : ProviderGateway {
                override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = null
            },
        )
        val outcome = client.invokeSingleAttempt(ProviderContract.METHOD_SET_CONFIG, "{}", null, "corr-3")
        assertFalse(outcome.ok)
        assertEquals(ErrorCodes.CHANNEL_PROVIDER_NULL, outcome.errorCode)
        assertTrue(AppLog.snapshot().any { it.code == ErrorCodes.CHANNEL_PROVIDER_NULL })
    }

    @Test
    fun rootCopyCommandUsesExactChmodAndModulePath() {
        val cmd = ProviderContract.buildRootCopyCommand("/data/user/0/com.mbios.line/files/module_config.json")
        assertTrue(cmd.contains(ProviderContract.MODULE_FALLBACK_PREFS_PATH))
        assertTrue(cmd.contains("chmod 0660"))
        assertTrue(cmd.contains("restorecon"))
    }
}
