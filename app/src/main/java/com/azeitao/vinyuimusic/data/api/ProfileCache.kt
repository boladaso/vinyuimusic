package com.azeitao.vinyuimusic.data.api

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.spotify.Spotify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-cached Spotify profile (display name + avatar) for the Home header,
 * fetched once per session via the `profileAttributes` GQL op (`Spotify.me()`).
 * Compose state so the avatar recomposes when the fetch lands.
 */
object ProfileCache {
    var name by mutableStateOf<String?>(null)
        private set
    var imageUrl by mutableStateOf<String?>(null)
        private set

    private val fetching = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var appContext: Context? = null

    fun ensure(context: Context) {
        appContext = context.applicationContext
        if (name != null) return
        if (!fetching.compareAndSet(false, true)) return
        scope.launch {
            try {
                if (SpotifyTokenProvider.ensureToken(context)) {
                    Spotify.me().onSuccess { user ->
                        name = user.displayName ?: user.id
                        // A URL do avatar aponta para o CDN do Facebook (conta
                        // vinculada) e falhava no Glide — baixa para arquivo local.
                        val biggest = user.images.maxByOrNull { it.height ?: 0 }?.url
                        imageUrl = ProfileAvatar.localPath(context, biggest)
                    }
                }
            } finally {
                fetching.set(false)
            }
        }
    }

    /**
     * Drops the cached profile so [ensure] refetches. Called on logout /
     * account switch — without it the Home header keeps showing the PREVIOUS
     * account's name and avatar until the process restarts.
     */
    fun invalidate() {
        name = null
        imageUrl = null
        appContext?.let { ProfileAvatar.clear(it) }
        appContext = null
    }
}
