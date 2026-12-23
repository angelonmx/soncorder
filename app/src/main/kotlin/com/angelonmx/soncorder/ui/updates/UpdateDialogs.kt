package com.angelonmx.soncorder.ui.updates

import android.content.Context
import android.os.Build
import androidx.appcompat.app.AlertDialog
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.updates.ApkAbi
import com.angelonmx.soncorder.updates.ChangelogEntry
import com.angelonmx.soncorder.updates.ChangelogStore
import com.angelonmx.soncorder.updates.UpdateInfo
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale

/**
 * Los dos dialogos del actualizador, en un solo sitio: los usa la pantalla de
 * actualizaciones y tambien la revision que corre al abrir la app.
 *
 * Cada dato va en su propia linea para que un lector de pantalla los lea por
 * separado, sin mezclar version, fecha, tamano y arquitectura en un parrafo.
 */
object UpdateDialogs {

    fun updateAvailable(
        context: Context,
        info: UpdateInfo,
        onInstall: () -> Unit,
        onLater: () -> Unit,
    ): AlertDialog = MaterialAlertDialogBuilder(context)
        .setTitle(R.string.upd_available_title)
        .setMessage(updateMessage(context, info))
        .setPositiveButton(R.string.upd_install_now) { _, _ -> onInstall() }
        .setNegativeButton(R.string.upd_not_now) { _, _ -> onLater() }
        .show()

    fun changelog(
        context: Context,
        entry: ChangelogEntry?,
        onDismiss: () -> Unit,
    ): AlertDialog {
        val title = if (entry == null || entry.versionName.isBlank()) {
            context.getString(R.string.upd_changelog_action)
        } else {
            context.getString(R.string.upd_changelog_title, entry.versionName)
        }
        val notes = ChangelogStore.notes(entry, Locale.getDefault().language)
        val message = buildString {
            if (entry != null && entry.date.isNotBlank()) {
                append(context.getString(R.string.upd_changelog_date, entry.date))
                append("\n\n")
            }
            if (notes.isEmpty()) {
                append(context.getString(R.string.upd_changelog_empty))
            } else {
                notes.forEachIndexed { index, line ->
                    if (index > 0) append("\n")
                    append("• ").append(line)
                }
            }
        }
        return MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.upd_close, null)
            .setOnDismissListener { onDismiss() }
            .show()
    }

    private fun updateMessage(context: Context, info: UpdateInfo): String {
        val lines = mutableListOf<String>()
        lines += context.getString(R.string.upd_new_version, info.versionName)
        lines += context.getString(R.string.upd_version_code_line, info.versionCode)
        val date = info.publishedAt.take(10)
        if (date.isNotBlank()) lines += context.getString(R.string.upd_release_date, date)
        if (info.apk.size > 0) {
            lines += context.getString(R.string.upd_apk_size, formatSize(info.apk.size))
        }
        val device = deviceAbi()
        lines += context.getString(R.string.upd_device_architecture_line, device)
        val apkAbi = ApkAbi.label(ApkAbi.normalize(listOf(info.apk.abi))).ifBlank { device }
        lines += context.getString(
            R.string.upd_download_line,
            context.getString(R.string.upd_download_full, apkAbi),
        )
        val notes = ChangelogStore.notes(
            ChangelogEntry(notes = info.notes),
            Locale.getDefault().language,
        )
        if (notes.isNotEmpty()) {
            lines += ""
            lines += context.getString(R.string.upd_changes_title)
            notes.forEach { lines += "• $it" }
        }
        return lines.joinToString("\n")
    }

    private fun deviceAbi(): String = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()

    private fun formatSize(bytes: Long): String =
        String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
}
