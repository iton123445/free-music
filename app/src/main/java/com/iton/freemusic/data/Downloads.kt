package com.iton.freemusic.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.iton.freemusic.musicApp
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

sealed interface DownloadState {
    data object Waiting : DownloadState
    data class Running(val progress: Float) : DownloadState
    data object Failed : DownloadState
}

private const val TAG = "download"
private const val SONG_TAG = "song:"
private const val MAX_ATTEMPTS = 4

/** Downloads carry on when the app is closed, and wait for a connection when there is none. */
class Downloads(context: Context) {
    private val work = WorkManager.getInstance(context)

    /** Unfinished and failed downloads, by song id. */
    val states: Flow<Map<String, DownloadState>> = work.getWorkInfosByTagFlow(TAG).map { infos ->
        buildMap {
            for (info in infos) {
                val id = info.tags.firstOrNull { it.startsWith(SONG_TAG) }?.removePrefix(SONG_TAG) ?: continue
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> put(id, DownloadState.Waiting)
                    WorkInfo.State.RUNNING ->
                        put(id, DownloadState.Running(info.progress.getFloat("progress", 0f)))
                    WorkInfo.State.FAILED -> put(id, DownloadState.Failed)
                    WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED -> Unit
                }
            }
        }
    }

    fun start(song: Song, wifiOnly: Boolean) {
        val network = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf("song" to song.toJson().toString()))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(SONG_TAG + song.id)
            .build()
        // KEEP: tapping twice does not download twice. A failed download can be started again.
        work.enqueueUniqueWork(TAG + song.id, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(songId: String) {
        work.cancelUniqueWork(TAG + songId)
    }
}

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext.musicApp
        val song = songFromJson(JSONObject(inputData.getString("song") ?: return@withContext Result.failure()))
        val url = song.streamUrl ?: return@withContext Result.failure()
        val fileName = fileNameFor(song.id, audioExtension(url) ?: "mp3")
        val file = File(app.store.musicDir, fileName)
        try {
            app.http.downloadTo(url, file) { progress ->
                setProgress(workDataOf("progress" to progress))
            }
        } catch (_: GoneException) {
            return@withContext Result.failure()
        } catch (_: IOException) {
            return@withContext if (runAttemptCount + 1 >= MAX_ATTEMPTS) Result.failure() else Result.retry()
        }
        val named = try {
            when {
                song.id.startsWith(FILE_LINK) -> readTags(song.id, song.title, file, app.store.artDir)
                song.id.startsWith(PODCAST) ->
                    song.copy(durationMs = readTags(song.id, song.title, file, artDir = null).durationMs)
                else -> song
            }
        } catch (_: IOException) {
            // The server sent something that isn't audio, such as an error page.
            file.delete()
            return@withContext Result.failure()
        }
        val artUrl = song.artUrl
        val artName = artUrl?.let { fileNameFor(it, "jpg") }
        val art = artName?.let { File(app.store.artDir, it) }
        if (artUrl != null && art != null && !art.exists()) {
            try {
                app.http.downloadTo(artUrl, art) {}
            } catch (_: IOException) {
                // A missing cover should not cost the user the song.
            }
        }
        app.store.add(
            named.copy(
                file = fileName,
                artFile = artName?.takeIf { art?.exists() == true } ?: named.artFile,
                streamUrl = url,
                addedAt = System.currentTimeMillis(),
            ),
        )
        Result.success()
    }
}

/** The file is gone or not ours to take, so trying again will not help. */
class GoneException(code: Int) : IOException("Server answered $code")

/** Writes to a side file first, so [target] only ever exists complete. */
internal suspend fun OkHttpClient.downloadTo(url: String, target: File, onProgress: suspend (Float) -> Unit) {
    val part = File(target.path + ".part")
    try {
        newCall(Request.Builder().url(url).build()).execute().use { response ->
            // A link that forwards to a streaming service is still that service's music.
            if (streamingApp(response.request.url.host) != null) throw GoneException(response.code)
            if (response.code in setOf(401, 403, 404, 410)) throw GoneException(response.code)
            if (!response.isSuccessful) throw IOException("Server answered ${response.code}")
            val total = response.body.contentLength()
            var done = 0L
            var shown = 0f
            part.outputStream().use { out ->
                val input = response.body.byteStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    done += n
                    val progress = if (total > 0) done.toFloat() / total else 0f
                    if (progress - shown >= 0.02f) {
                        shown = progress
                        onProgress(progress)
                    }
                }
            }
            if (done == 0L || (total > 0 && done != total)) throw IOException("Download was cut off")
        }
        if (!part.renameTo(target)) throw IOException("Could not save the file")
    } finally {
        part.delete()
    }
}

internal fun fileNameFor(id: String, extension: String): String =
    MessageDigest.getInstance("SHA-1").digest(id.toByteArray())
        .joinToString("") { "%02x".format(it) } + "." + extension
