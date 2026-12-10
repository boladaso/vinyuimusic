package com.azeitao.vinyuimusic.ui.viewmodel

import android.content.Context
import android.net.ConnectivityManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.azeitao.vinyuimusic.data.api.Response
import com.azeitao.vinyuimusic.data.entity.AlbumsModel
import com.azeitao.vinyuimusic.data.entity.ArtistsModel
import com.azeitao.vinyuimusic.data.entity.HomeFeedModel
import com.azeitao.vinyuimusic.data.preferences.HomeFeedCache
import com.azeitao.vinyuimusic.ui.repository.AppRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: AppRepository,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val _albums: MutableStateFlow<Response<List<AlbumsModel>>> = MutableStateFlow(Response.Loading())
    val albums: StateFlow<Response<List<AlbumsModel>>> = _albums

    private val _artists: MutableStateFlow<Response<List<ArtistsModel>>> = MutableStateFlow(Response.Loading())
    val artists: StateFlow<Response<List<ArtistsModel>>> = _artists

    private val _home: MutableStateFlow<Response<HomeFeedModel>> = MutableStateFlow(Response.Loading())
    val home: StateFlow<Response<HomeFeedModel>> = _home

    /** Quando o feed atual veio da rede (0 = nunca). Vem do cache em disco. */
    private val _updatedAt: MutableStateFlow<Long> = MutableStateFlow(HomeFeedCache.timestamp(appContext))
    val updatedAt: StateFlow<Long> = _updatedAt

    /** true quando não há internet — a Home mostra o feed salvo + aviso. */
    private val _offline: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline

    /** true enquanto um refresh manual está em andamento (botão girando). */
    private val _refreshing: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    init {
        fetchHome()
        fetchArtists()
        fetchAlbums()
    }

    private fun fetchHome(force: Boolean = false) = viewModelScope.launch(Dispatchers.IO) {
        try {
            if (force) repository.refreshHomeFeed()
            repository.provideHomeFeed().collect { feed ->
                _home.value = feed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _home.value = Response.Error(e.message ?: "Failed to load home")
        } finally {
            // O timestamp só muda quando a REDE gravou um feed novo; offline ele
            // continua sendo o do cache — daí o "Atualizado às HH:mm" honesto.
            _updatedAt.value = HomeFeedCache.timestamp(appContext)
            _offline.value = !isOnline()
            _refreshing.value = false
        }
    }

    private fun fetchArtists() = viewModelScope.launch(Dispatchers.IO) {
        try {
            repository.provideArtists().collect { artists ->
                _artists.value = artists
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _artists.value = Response.Error(e.message ?: "Failed to load artists")
        }
    }

    private fun fetchAlbums() = viewModelScope.launch(Dispatchers.IO) {
        try {
            repository.provideAlbums().collect { album ->
                _albums.value = album
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _albums.value = Response.Error(e.message ?: "Failed to load albums")
        }
    }

    /** Botão de atualizar: ignora o cache de processo e busca tudo de novo.
     *  A lista atual continua visível (o fluxo reemite o cache e depois o novo). */
    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        fetchHome(force = true)
        fetchArtists()
        fetchAlbums()
    }

    private fun isOnline(): Boolean = runCatching {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        cm?.activeNetwork != null
    }.getOrDefault(true)
}