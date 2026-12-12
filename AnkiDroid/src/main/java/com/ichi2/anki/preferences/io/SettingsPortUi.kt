// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.preferences.io

import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.utils.show
import kotlinx.coroutines.launch

class SettingsPortUi(private val host: Fragment) {
    private val strategy by lazy { SettingsPortStrategy(SharedPreferencesStoreAdapter(Prefs.sharedPrefs), SettingsPortRegistry.sharedMemento) }
    private val createDoc = host.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) strategy.exportLocal(saf(uri)).fold(
            { snack(R.string.sio_export_ok, it.exportedCount, it.strippedCount) },
            { host.showSnackbar(R.string.sio_io_err) },
        )
    }
    private val openDoc = host.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) strategy.previewLocalImport(saf(uri)).fold(::showPreview) { host.showSnackbar(R.string.sio_io_err) }
    }

    fun openMenu() {
        val m = strategy.memento
        val items = arrayOf(
            s(R.string.sio_local_exp), s(R.string.sio_local_imp),
            s(R.string.sio_cloud_exp), s(R.string.sio_cloud_imp),
            s(R.string.sio_undo, m.undoCount), s(R.string.sio_redo, m.redoCount),
        )
        AlertDialog.Builder(host.requireContext()).show {
            setTitle(R.string.sio_title)
            setItems(items) { _, i ->
                when (i) {
                    0 -> createDoc.launch("ankidroid-settings.json")
                    1 -> openDoc.launch(arrayOf("application/json", "text/plain"))
                    2 -> host.viewLifecycleOwner.lifecycleScope.launch {
                        strategy.backupToCloud(SettingsPortRegistry.cloudCarrier).fold(
                            { snack(R.string.sio_export_ok, it.exportedCount, it.strippedCount) },
                            { host.showSnackbar(R.string.sio_cloud_na) },
                        )
                    }
                    3 -> host.viewLifecycleOwner.lifecycleScope.launch {
                        strategy.previewCloudImport(SettingsPortRegistry.cloudCarrier).fold(::showPreview) { host.showSnackbar(R.string.sio_cloud_na) }
                    }
                    4 -> host.showSnackbar(if (strategy.undo()) R.string.sio_undo_ok else R.string.sio_no_hist)
                    5 -> host.showSnackbar(if (strategy.redo()) R.string.sio_redo_ok else R.string.sio_no_hist)
                }
            }
            setNegativeButton(CommonString.dialog_cancel, null)
        }
    }

    private fun showPreview(p: ImportPreview) {
        if (!p.isValid) { snack(R.string.sio_invalid, p.errors.firstOrNull().orEmpty()); return }
        AlertDialog.Builder(host.requireContext()).show {
            setTitle(R.string.sio_preview_title)
            setMessage(s(R.string.sio_preview_msg, p.addedOrChangedCount, p.skippedUnknownKeys.size, p.strippedForbiddenKeys.size))
            setPositiveButton(CommonString.dialog_ok) { _, _ ->
                val r = strategy.commitImport(p)
                if (r.applied) snack(R.string.sio_import_ok, r.appliedCount) else snack(R.string.sio_invalid, r.errors.firstOrNull().orEmpty())
            }
            setNegativeButton(CommonString.dialog_cancel, null)
        }
    }

    private fun s(id: Int, vararg a: Any) = host.getString(id, *a)
    private fun snack(id: Int, vararg a: Any) = host.showSnackbar(s(id, *a))
    private fun saf(uri: Uri) = object : LocalSettingsCarrier {
        override fun write(json: String) = runCatching { host.requireContext().contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(json) } }
        override fun read() = runCatching { host.requireContext().contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
    }
}
