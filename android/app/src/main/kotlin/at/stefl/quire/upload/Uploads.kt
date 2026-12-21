package at.stefl.quire.upload

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import at.stefl.quire.QuireApp
import at.stefl.quire.places.Address
import at.stefl.quire.places.UploadResult
import at.stefl.quire.places.WebDav
import at.stefl.quire.places.WebDavUrls
import at.stefl.quire.store.Recent
import at.stefl.quire.store.Secrets
import at.stefl.quire.store.Store
import java.io.File
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * The upload queue (spec/places.md): a PDF for a WebDAV place waits in [folder] until it is
 * uploaded. WorkManager runs each upload when the network is there; a failure is tried again after
 * the waits of [RetrySchedule].
 */
object Uploads {
    /** The PDFs that wait, by the id of their entry in "Recently saved". */
    fun folder(context: Context) = File(context.filesDir, "queue")

    fun file(context: Context, entryId: String) = File(folder(context), "$entryId.pdf")

    /** Uploads the entry [entryId] when the network is there, after [delay]. */
    fun enqueue(
        context: Context,
        entryId: String,
        failures: Int = 0,
        delay: Duration = Duration.ZERO,
        refusals: Int = 0,
    ) {
        val request =
            OneTimeWorkRequestBuilder<UploadWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setInitialDelay(delay)
                .setInputData(
                    workDataOf(ENTRY to entryId, FAILURES to failures, REFUSALS to refusals)
                )
                .build()
        // From a worker that failed, the next try is appended to it, so it starts after it ends.
        val policy =
            if (failures > 0) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE
        WorkManager.getInstance(context).enqueueUniqueWork(name(entryId), policy, request)
    }

    /**
     * Tries every waiting upload now (the tap on the banner of Home), or those of [ids]. An upload
     * that runs goes on: starting it again could put the same scan on the server twice.
     */
    suspend fun retryAll(context: Context, store: Store, ids: Set<String>? = null) {
        val work = WorkManager.getInstance(context)
        val waiting =
            store.settings.value.recent.filter { entry ->
                entry.state != Recent.State.DONE &&
                    (ids == null || entry.id in ids) &&
                    work.getWorkInfosForUniqueWorkFlow(name(entry.id)).first().none {
                        it.state == WorkInfo.State.RUNNING
                    }
            }
        store.update { settings ->
            settings.copy(
                recent =
                    settings.recent.map {
                        if (it.state == Recent.State.FAILED && (ids == null || it.id in ids))
                            it.copy(state = Recent.State.WAITING, problem = null)
                        else it
                    }
            )
        }
        waiting.forEach { enqueue(context, it.id) }
    }

    /** Stops the uploads of [entryIds] and removes their PDFs (their place was deleted). */
    fun cancel(context: Context, entryIds: List<String>) {
        val work = WorkManager.getInstance(context)
        entryIds.forEach {
            work.cancelUniqueWork(name(it))
            file(context, it).delete()
        }
    }

    private fun name(entryId: String) = "upload-$entryId"

    internal const val ENTRY = "entry"
    internal const val FAILURES = "failures"
    internal const val REFUSALS = "refusals"
}

/** Uploads one PDF of the queue. */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = (applicationContext as QuireApp).store
        val entryId = inputData.getString(Uploads.ENTRY) ?: return Result.failure()
        val failures = inputData.getInt(Uploads.FAILURES, 0)
        val refusals = inputData.getInt(Uploads.REFUSALS, 0)
        val settings = store.settings.value
        val entry = settings.recent.firstOrNull { it.id == entryId }
        val place = entry?.let { settings.place(it.placeId) }
        val file = Uploads.file(applicationContext, entryId)
        if (entry == null || place == null || !file.exists()) {
            file.delete()
            // Nothing is left to send (the place or the PDF is gone): the entry does not wait
            // for ever in Recently saved.
            if (entry != null && entry.state != Recent.State.DONE) {
                store.update { s -> s.copy(recent = s.recent.filterNot { it.id == entryId }) }
            }
            return Result.failure()
        }
        // The place was checked when it was added, so its address is valid (and HTTP allowed).
        val address = (WebDavUrls.address(place.address, allowHttp = true) as? Address.Ok)?.url
        // A password the Keystore cannot open any more must be typed again, as a refused one.
        val password = runCatching { Secrets.decrypt(place.secret) }.getOrNull()
        val result =
            if (address == null || password == null) {
                UploadResult.Auth
            } else {
                withContext(Dispatchers.IO) {
                    WebDav()
                        .upload(
                            WebDavUrls.root(place.kind, address, place.user),
                            place.folder,
                            place.user,
                            password,
                            entry.name.removeSuffix(".pdf"),
                            file,
                        )
                }
            }
        when (result) {
            // Done first: if the app ends between, the PDF stays, but it is never sent twice.
            is UploadResult.Done -> {
                setState(store, entryId, Recent.State.DONE, result.name)
                file.delete()
            }
            UploadResult.Auth ->
                setState(store, entryId, Recent.State.FAILED, problem = Recent.Problem.AUTH)
            is UploadResult.Refused ->
                if (RetrySchedule.givesUp(refusals + 1)) {
                    val problem =
                        when {
                            result.folder -> Recent.Problem.FOLDER
                            result.full -> Recent.Problem.FULL
                            else -> Recent.Problem.REFUSED
                        }
                    setState(store, entryId, Recent.State.FAILED, problem = problem)
                } else {
                    Uploads.enqueue(
                        applicationContext,
                        entryId,
                        failures + 1,
                        RetrySchedule.delay(failures + 1),
                        refusals + 1,
                    )
                }
            UploadResult.Retry ->
                Uploads.enqueue(
                    applicationContext,
                    entryId,
                    failures + 1,
                    RetrySchedule.delay(failures + 1),
                    refusals,
                )
        }
        return Result.success()
    }

    private suspend fun setState(
        store: Store,
        id: String,
        state: Recent.State,
        name: String? = null,
        problem: Recent.Problem? = null,
    ) {
        store.update { settings ->
            settings.copy(
                recent =
                    settings.recent.map {
                        if (it.id == id)
                            it.copy(state = state, name = name ?: it.name, problem = problem)
                        else it
                    }
            )
        }
    }
}
