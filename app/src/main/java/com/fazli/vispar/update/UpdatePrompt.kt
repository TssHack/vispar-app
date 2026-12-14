package com.fazli.vispar.update

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.fazli.vispar.BuildConfig
import com.fazli.vispar.R
import com.fazli.vispar.ui.glass.DialogAction
import com.fazli.vispar.ui.glass.DialogActionStyle
import com.fazli.vispar.ui.glass.DialogHeader
import com.fazli.vispar.ui.glass.Glass
import com.fazli.vispar.ui.glass.GlassDialog
import com.fazli.vispar.ui.glass.GlassStyle
import com.fazli.vispar.ui.glass.GlassSurface
import com.fazli.vispar.ui.glass.GlassType
import com.kyant.shapes.RoundedRectangle

/**
 * Checks GitHub Releases once per app launch and notifies the user with a liquid glass dialog when
 * a newer version is available. Silent on network errors.
 */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current
    var available by remember { mutableStateOf<UpdateInfo?>(null) }

    LaunchedEffect(Unit) {
        val result = UpdateChecker.checkForUpdate(context)
        if (result is UpdateCheckResult.Available && UpdateChecker.shouldNotify(context, result.info.tagName)) {
            available = result.info
        }
    }

    available?.let { info ->
        UpdateAvailableDialog(
            info = info,
            onDismiss = {
                UpdateChecker.markDismissed(context, info.tagName)
                available = null
            }
        )
    }
}

@Composable
fun UpdateAvailableDialog(
    info: UpdateInfo,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = Glass.colors

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    GlassDialog(onDismissRequest = onDismiss) {
        DialogHeader(
            title = stringResource(R.string.update_available),
            message = stringResource(R.string.update_available_version_msg, info.versionName, BuildConfig.VERSION_NAME),
            icon = Icons.Rounded.SystemUpdate,
        )
        if (info.notes.isNotBlank()) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedRectangle(18.dp),
                style = GlassStyle.Clear,
            ) {
                Text(
                    text = info.notes,
                    style = GlassType.Caption,
                    color = colors.contentSecondary,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
        DialogAction(
            text = stringResource(R.string.download),
            icon = Icons.Rounded.Download,
            onClick = {
                openUrl(info.downloadUrl)
                onDismiss()
            },
            style = DialogActionStyle.Primary,
        )
        if (info.releaseUrl.isNotBlank() && info.releaseUrl != info.downloadUrl) {
            DialogAction(
                text = stringResource(R.string.view_on_github),
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = {
                    openUrl(info.releaseUrl)
                    onDismiss()
                },
                style = DialogActionStyle.Secondary,
            )
        }
        DialogAction(
            text = stringResource(R.string.later),
            onClick = onDismiss,
            style = DialogActionStyle.Plain,
        )
    }
}
