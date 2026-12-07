package com.eelam.tototwende.feature.bus.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.eelam.tototwende.feature.bus.R

/**
 * Shown once on the chooser after the school revoked this tablet: its trip data, roster
 * and token were erased (notes 07 §1.3), so it has to be enrolled again to be a bus tablet.
 */
@Composable
fun BusRevokedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.revoked_title)) },
        text = { Text(stringResource(R.string.revoked_body)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}
