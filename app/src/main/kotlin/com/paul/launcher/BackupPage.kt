package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.paul.launcher.ui.theme.groupShape
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_BACKUP_CHARS = 1_000_000
private val BACKUP_IMPORT_TYPES = arrayOf("application/json", "text/plain", "application/octet-stream")

/** The two system file pickers behind the Backup page: [export] asks where to save a file called `name`, [import] which file to read. */
internal class BackupPickers(val export: (name: String) -> Unit, val import: () -> Unit)

/** Opens the system pickers and passes what they return (null: cancelled) to [onExported] and [onImported]. */
@Composable
internal fun rememberSystemPickers(onExported: (Uri?) -> Unit, onImported: (Uri?) -> Unit): BackupPickers {
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), onExported)
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), onImported)
    return remember(export, import) { BackupPickers({ export.launch(it) }, { import.launch(BACKUP_IMPORT_TYPES) }) }
}

/** The name an export is offered under: `drawerkin-settings-YYYY-MM-DD.json` for [today]. */
internal fun backupFileName(today: LocalDate = LocalDate.now()): String = "drawerkin-settings-$today.json"

/**
 * The Backup page: Export writes the settings to a file the owner picks, Import reads one back and, once the owner
 * confirms, hands it to [onSettingsChange] like any other change. [pickers] opens the system file pickers.
 */
@Composable
internal fun BackupPage(
    settings: LauncherSettings,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    pickers: @Composable (onExported: (Uri?) -> Unit, onImported: (Uri?) -> Unit) -> BackupPickers = { e, i -> rememberSystemPickers(e, i) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val screen = currentScreenDp()
    val host = LocalWidgetHost.current
    var pending by remember { mutableStateOf<ImportResult.Ok?>(null) }

    val picker = pickers(
        { uri -> if (uri != null) scope.launch { exportTo(context, uri, settings) } },
        { uri ->
            if (uri != null) {
                val live = host?.appWidgetIds?.toSet().orEmpty()
                scope.launch {
                    val widgetProviderOf = { id: Int -> if (id in live) providerOf(context, id) else null }
                    pending = importFrom(context, uri, screen, widgetProviderOf, workSerial(context))
                }
            }
        },
    )

    SettingsPage(stringResource(R.string.category_backup), onBack, modifier) {
        SettingsGroup {
            SettingsRow(
                stringResource(R.string.backup_export),
                supporting = stringResource(R.string.backup_export_hint),
                shape = groupShape(0, 2),
                onClick = { picker.export(backupFileName()) },
            )
            SettingsRow(
                stringResource(R.string.backup_import),
                supporting = stringResource(R.string.backup_import_hint),
                shape = groupShape(1, 2),
                onClick = { picker.import() },
            )
        }
    }

    pending?.let { ok ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.backup_replace_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.backup_replace_message))
                    if (ok.unavailableWidgets > 0) {
                        Text(pluralStringResource(R.plurals.backup_unavailable_widgets, ok.unavailableWidgets, ok.unavailableWidgets))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    onSettingsChange(ok.settings)
                    toast(context, R.string.backup_imported)
                }) { Text(stringResource(R.string.backup_replace)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.backup_cancel)) } },
        )
    }
}

private fun providerOf(context: Context, id: Int): String? =
    AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider?.flattenToString()

private fun toast(context: Context, message: Int) =
    ContextCompat.getMainExecutor(context).execute { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }

/** Writes [settings] to [uri] off the main thread, then says whether it worked. */
private suspend fun exportTo(context: Context, uri: Uri, settings: LauncherSettings) {
    val saved = withContext(Dispatchers.IO) {
        try {
            val json = exportSettings(settings) { providerOf(context, it) }
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")
            out.use { it.write(json.toByteArray()) }
            true
        } catch (_: Exception) {
            false
        }
    }
    toast(context, if (saved) R.string.backup_exported else R.string.backup_export_failed)
}

/** Reads the file at [uri] off the main thread; the settings to confirm, or null after a toast says why not. */
private suspend fun importFrom(
    context: Context,
    uri: Uri,
    screen: ScreenDp,
    liveProviderOf: (Int) -> String?,
    workSerial: Long?,
): ImportResult.Ok? {
    val read = withContext(Dispatchers.IO) {
        try {
            val text = context.contentResolver.openInputStream(uri)?.use { it.reader().readCapped() } ?: throw IOException("no stream")
            if (text.length > MAX_BACKUP_CHARS) ImportResult.NotSettings else importSettings(text, screen, liveProviderOf, workSerial)
        } catch (_: Exception) {
            null
        }
    }
    when (read) {
        is ImportResult.Ok -> return read
        ImportResult.NotSettings -> toast(context, R.string.backup_not_settings)
        ImportResult.NewerVersion -> toast(context, R.string.backup_newer_version)
        null -> toast(context, R.string.backup_read_failed)
    }
    return null
}

/** Up to [MAX_BACKUP_CHARS] + 1 characters, so a longer file is seen as too long without being read whole. */
private fun java.io.Reader.readCapped(): String {
    val buffer = CharArray(MAX_BACKUP_CHARS + 1)
    var length = 0
    while (length < buffer.size) {
        val n = read(buffer, length, buffer.size - length)
        if (n < 0) break
        length += n
    }
    return String(buffer, 0, length)
}
