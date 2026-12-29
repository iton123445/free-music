package com.iton.freemusic.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ImportResult(val added: Int, val duplicates: Int, val failed: Int) {
    val message: String
        get() = listOfNotNull(
            "Added ${songCount(added)}".takeIf { added > 0 },
            "${songCount(duplicates)} already in your library".takeIf { duplicates > 0 },
            "couldn't read ${if (failed == 1) "1 file" else "$failed files"}".takeIf { failed > 0 },
        ).joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "No audio files found" }
}

/** Copies the user's own audio files into the library. The originals are left alone. */
class Importer(private val context: Context, private val store: LibraryStore) {
    suspend fun folder(tree: Uri, onProgress: (Int, Int) -> Unit): ImportResult {
        val files = withContext(Dispatchers.IO) {
            DocumentFile.fromTreeUri(context, tree)?.let(::audioIn).orEmpty()
        }
        return files(files, onProgress)
    }

    suspend fun files(uris: List<Uri>, onProgress: (Int, Int) -> Unit): ImportResult =
        withContext(Dispatchers.IO) {
            var added = 0
            var duplicates = 0
            var failed = 0
            uris.forEachIndexed { i, uri ->
                onProgress(i, uris.size)
                try {
                    if (importOne(uri)) added++ else duplicates++
                } catch (_: IOException) {
                    failed++
                } catch (_: SecurityException) {
                    failed++
                }
            }
            ImportResult(added, duplicates, failed)
        }

    private fun audioIn(folder: DocumentFile): List<Uri> = folder.listFiles().flatMap { entry ->
        when {
            entry.isDirectory -> audioIn(entry)
            entry.type.orEmpty().startsWith("audio/") -> listOf(entry.uri)
            else -> emptyList()
        }
    }

    /** Returns false when the same file was imported before. */
    private fun importOne(uri: Uri): Boolean {
        val (name, size) = describe(uri)
        val id = "import:$size:$name"
        if (id in store.library.value.byId) return false

        val extension = name.substringAfterLast('.', "").lowercase()
            .takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) } ?: "mp3"
        val target = File(store.musicDir, fileNameFor(id, extension))
        val part = File(target.path + ".part")
        val song = try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $name")
            input.use { from -> part.outputStream().use { from.copyTo(it) } }
            readTags(id, titleFromFileName(name), part, store.artDir).copy(file = target.name)
        } catch (e: IOException) {
            part.delete()
            throw e
        }
        if (!part.renameTo(target)) {
            part.delete()
            throw IOException("Could not save $name")
        }
        store.add(song)
        return true
    }

    private fun describe(uri: Uri): Pair<String, Long> {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        context.contentResolver.query(uri, columns, null, null, null)?.use { row ->
            if (row.moveToFirst()) return (row.getString(0) ?: "Untitled") to row.getLong(1)
        }
        return (uri.lastPathSegment ?: "Untitled") to 0L
    }
}

/** Reads the names stored inside an audio file. The cover is kept only when there is an [artDir]. */
internal fun readTags(id: String, fallbackTitle: String, file: File, artDir: File?): Song {
    val tags = MediaMetadataRetriever()
    try {
        tags.setDataSource(file.path)
        fun tag(key: Int) = tags.extractMetadata(key)?.trim()?.ifEmpty { null }
        if (tag(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == null) throw IOException("$fallbackTitle has no audio")
        val art = artDir?.let { dir ->
            tags.embeddedPicture?.let { bytes ->
                fileNameFor(id, "jpg").also { File(dir, it).writeBytes(bytes) }
            }
        }
        return Song(
            id = id,
            title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: fallbackTitle,
            artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "Unknown artist",
            album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "Unknown album",
            durationMs = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
            track = tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore('/')?.toIntOrNull() ?: 0,
            artFile = art,
            addedAt = System.currentTimeMillis(),
        )
    } catch (e: RuntimeException) {
        // MediaMetadataRetriever reports unreadable files this way.
        throw IOException("Cannot read $fallbackTitle", e)
    } finally {
        tags.release()
    }
}
