package com.mbios.line.ui.about

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.core.BuildMetadata
import com.mbios.line.core.ProviderContract
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.state.ControllerUiState

@Composable
fun AboutScreen(
    uiState: ControllerUiState,
    onOpenLogViewer: () -> Unit,
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.about_title),
                style = MaterialTheme.typography.headlineMedium,
            )
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    KeyValueRow(label = stringResource(R.string.label_app_name), value = stringResource(R.string.app_name))
                    KeyValueRow(label = stringResource(R.string.label_app_version), value = BuildMetadata.versionName, monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_creator), value = BuildMetadata.CREATOR_HANDLE)
                    KeyValueRow(label = stringResource(R.string.label_target_package), value = TargetVersion.TARGET_PACKAGE, monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_expected_version), value = TargetVersion.TARGET_VERSION, monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_reference_package), value = TargetVersion.REFERENCE_PACKAGE, monospace = true)
                    KeyValueRow(
                        label = stringResource(R.string.label_reference_version),
                        value = "${TargetVersion.REFERENCE_VERSION} (${uiState.referenceInstalledVersion ?: stringResource(R.string.value_optional)})",
                        monospace = true,
                    )
                    KeyValueRow(label = stringResource(R.string.label_channel), value = uiState.activeChannel.label, monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_transition_reason), value = uiState.channelReason, monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_module_package), value = ProviderContract.MODULE_PACKAGE, monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_schema_version), value = ConfigSchema.CURRENT_SCHEMA_VERSION.toString(), monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_signature_state), value = uiState.signatureStatus.code, monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_build_hash), value = BuildMetadata.buildHash, monospace = true)
                    KeyValueRow(label = stringResource(R.string.label_log_status), value = stringResource(R.string.about_error_count, uiState.errorCount))
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { openExternalUrl(context, BuildMetadata.CREATOR_TELEGRAM_URL) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.about_open_creator, BuildMetadata.CREATOR_HANDLE)) }

                    OutlinedButton(
                        onClick = { openExternalUrl(context, BuildMetadata.SUPPORT_GROUP_URL) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.about_open_support)) }

                    OutlinedButton(
                        onClick = onOpenLogViewer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.about_open_logs)) }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.label_license),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.about_license_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun openExternalUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
