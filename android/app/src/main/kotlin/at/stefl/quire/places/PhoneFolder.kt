package at.stefl.quire.places

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import at.stefl.quire.DocumentName
import at.stefl.quire.MainActivity
import java.io.File

/** Saving on the phone: a folder the user picked once (Storage Access Framework). */
object PhoneFolder {
    /** Keeps the permission for the picked [tree] across restarts; returns the folder's name. */
    fun keep(context: Context, tree: Uri): String {
        context.contentResolver.takePersistableUriPermission(
            tree,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        return DocumentFile.fromTreeUri(context, tree)?.name ?: "Open Scanner"
    }

    /**
     * True if the folder can still be written (it may have been deleted, or the permission gone).
     */
    fun usable(context: Context, tree: String): Boolean =
        DocumentFile.fromTreeUri(context, tree.toUri())?.let { it.exists() && it.canWrite() } ==
            true

    /** Copies [pdf] into the folder as `<name>.pdf` (or the next free name); the new document. */
    fun save(context: Context, tree: String, name: String, pdf: File): DocumentFile {
        val folder = requireNotNull(DocumentFile.fromTreeUri(context, tree.toUri()))
        val taken = folder.listFiles().mapNotNull { it.name }.toSet()
        val fileName = DocumentName.firstFree(name) { it in taken }
        val document =
            requireNotNull(folder.createFile("application/pdf", fileName)) {
                "the folder did not make $fileName"
            }
        try {
            requireNotNull(context.contentResolver.openOutputStream(document.uri)).use { out ->
                pdf.inputStream().use { it.copyTo(out) }
            }
        } catch (e: Exception) {
            // No empty or cut file is left in the folder.
            document.delete()
            throw e
        }
        return document
    }
}

/** The share sheet with PDFs, through the FileProvider of the app. */
object Share {
    /** The folder of the PDFs being shared (cleared before each share). */
    fun folder(context: Context) = File(context.cacheDir, "share")

    /** The share sheet; with [tellChosen], [ShareReceiver] hears when an app is picked. */
    fun intent(context: Context, files: List<File>, tellChosen: Boolean = false): Intent {
        val uris = files.map {
            FileProvider.getUriForFile(context, "${context.packageName}.files", it)
        }
        val send =
            if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE)
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        send.type = "application/pdf"
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Not to this app itself: it takes PDFs shared to it (spec/scanned.md).
        val notHere = arrayOf(ComponentName(context, MainActivity::class.java))
        if (!tellChosen) {
            return Intent.createChooser(send, null)
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, notHere)
        }
        // Mutable: the share sheet adds the app that was picked.
        val flags =
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val callback =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ShareReceiver::class.java).setPackage(context.packageName),
                flags,
            )
        return Intent.createChooser(send, null, callback.intentSender)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, notHere)
    }
}
