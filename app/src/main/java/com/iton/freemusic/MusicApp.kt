package com.iton.freemusic

import android.app.Application
import android.content.Context
import com.iton.freemusic.data.ArchiveCatalog
import com.iton.freemusic.data.LibraryStore
import com.iton.freemusic.data.LinkResolver
import com.iton.freemusic.playback.PlayerConnection
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

class MusicApp : Application() {
    val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    val store by lazy { LibraryStore(filesDir) }
    val catalog by lazy { ArchiveCatalog(http) }
    val links by lazy { LinkResolver(http, catalog) }
    val player by lazy { PlayerConnection(this) }
}

val Context.musicApp: MusicApp get() = applicationContext as MusicApp
