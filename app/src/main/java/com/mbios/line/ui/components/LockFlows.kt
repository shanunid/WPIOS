package com.mbios.line.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mbios.line.R

/**
 * Multi-step enrollment dialog: lock type -> credential -> recovery question/answer -> confirm.
 */
@Composable
fun LockEnrollmentDialog(
    title: String,
    initialLockType: String,
    onDismiss: () -> Unit,
    onComplete: (lockType: String, credential: String, recoveryQuestion: String, recoveryAnswer: String) -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var lockType by remember { mutableStateOf(if (initialLockType == "none") "pin" else initialLockType) }
    var credential by remember { mutableStateOf("") }
    var recoveryQuestion by remember { mutableStateOf("") }
    var recoveryAnswer by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (step) {
                    0 -> {
                        Text(stringResource(R.string.lock_step_type))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("pin", "pattern", "biometric").forEach { option ->
                                FilterChip(
                                    selected = lockType == option,
                                    onClick = { lockType = option },
                                    label = { Text(option.uppercase()) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                )
                            }
                        }
                    }
                    1 -> {
                        Text(stringResource(R.string.lock_step_credential))
                        if (lockType == "pin") {
                            IosPinPad(
                                enteredLength = credential.length,
                                maxLength = 4,
                                onDigit = { d -> if (credential.length < 4) credential += d },
                                onBackspace = { if (credential.isNotEmpty()) credential = credential.dropLast(1) },
                            )
                        } else {
                            OutlinedTextField(
                                value = credential,
                                onValueChange = { credential = it },
                                label = { Text(stringResource(R.string.lock_credential_label)) },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    2 -> {
                        Text(stringResource(R.string.lock_step_recovery))
                        OutlinedTextField(
                            value = recoveryQuestion,
                            onValueChange = { recoveryQuestion = it },
                            label = { Text(stringResource(R.string.lock_recovery_question)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = recoveryAnswer,
                            onValueChange = { recoveryAnswer = it },
                            label = { Text(stringResource(R.string.lock_recovery_answer)) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> {
                        Text(stringResource(R.string.lock_step_confirm, lockType.uppercase()))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (step < 3) {
                        step += 1
                    } else {
                        onComplete(lockType, credential, recoveryQuestion, recoveryAnswer)
                        onDismiss()
                    }
                },
                enabled = when (step) {
                    1 -> credential.length >= 4 || lockType == "biometric"
                    2 -> recoveryQuestion.isNotBlank() && recoveryAnswer.isNotBlank()
                    else -> true
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(if (step < 3) R.string.action_next else R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Unlock verification dialog. Never leaks which credential type is enrolled on failure.
 */
@Composable
fun LockUnlockDialog(
    title: String,
    failedAttempts: Int,
    onVerify: (String, (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        failed = false
                    },
                    label = { Text(stringResource(R.string.lock_credential_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (failed || failedAttempts > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.lock_invalid_generic, failedAttempts),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = {
                    onVerify(input) { ok ->
                        if (ok) onDismiss() else failed = true
                    }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_unlock))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
