package com.atlas.stream.ui.update

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.atlas.stream.BuildConfig
import com.atlas.stream.data.update.AvailableUpdate
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.TextSecondary

/**
 * Shows the available app update. Optional updates can be closed with "Later".
 * Required updates cannot be closed and block the app until the user updates.
 */
@Composable
fun UpdateDialog(
    update: AvailableUpdate,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val required = update.required

    Dialog(
        onDismissRequest = { if (!required) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !required,
            dismissOnClickOutside = !required,
        ),
    ) {
        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            fillTopAlpha = 0.97f,
            fillBottomAlpha = 0.93f,
            borderAlpha = 0.2f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                EyebrowText(if (required) "Required update" else "Update available")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Atlas ${update.versionName} is ready",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ivory,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "You have version ${BuildConfig.VERSION_NAME}. " +
                        if (required) {
                            "Install the new version to continue."
                        } else {
                            "Install the new version when it is convenient for you."
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                if (update.notes.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "What is new",
                        style = MaterialTheme.typography.titleSmall,
                        color = Ivory,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = update.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!required) {
                        GlassPillButton(
                            text = "Later",
                            icon = Icons.Rounded.Close,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 13.dp),
                        )
                    }
                    PrimaryPillButton(
                        text = "Update now",
                        icon = Icons.Rounded.SystemUpdateAlt,
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.url)))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 13.dp),
                    )
                }
            }
        }
    }
}
