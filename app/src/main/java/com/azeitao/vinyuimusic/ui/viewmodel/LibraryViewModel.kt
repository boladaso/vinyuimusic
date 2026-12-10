package com.azeitao.vinyuimusic.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.azeitao.vinyuimusic.data.api.Response
import com.azeitao.vinyuimusic.data.entity.AccountModel
import com.azeitao.vinyuimusic.data.entity.LibraryEntry
import com.azeitao.vinyuimusic.data.preferences.cacheFollowedArtists
import com.azeitao.vinyuimusic.data.preferences.cacheLibraryEntries
import com.azeitao.vinyuimusic.data.preferences.getCachedFollowedArtists
import com.azeitao.vinyuimusic.data.preferences.getCachedLibraryEntries
import com.azeitao.vinyuimusic.ui.repository.AppRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: AppRepository,
    @ApplicationContext private val context: android.content.Context,
) : ViewModel() {

    private val _entries: MutableStateFlow<Response<List<LibraryEntry>>> = MutableStateFlow(Response.Loading())
    val entries: StateFlow<Response<List<LibraryEntry>>> = _entries

    private val _account: MutableStateFlow<Response<AccountModel>> = MutableStateFlow(Response.Loading())
    val account: StateFlow<Response<AccountModel>> = _account

    private val _followedArtists: MutableStateFlow<List<com.azeitao.vinyuimusic.data.entity.ArtistsModel>> =
        MutableStateFlow(emptyList())
    val followedArtists: StateFlow<List<com.azeitao.vinyuimusic.data.entity.ArtistsModel>> = _followedArtists

    init {
        load()
        loadAccount()
        loadFollowedArtists()
    }

    fun load() = viewModelScope.launch(Dispatchers.IO) {
        // Seed UI with the last-seen library immediately so it's visible offline
        // (disk reads run on IO, not on the main thread at VM construction).
        val cached = getCachedLibraryEntries(context)
        if (cached.isNotEmpty() && _entries.value !is Response.Success) {
            _entries.value = Response.Success(cached)
        }
        try {
            repository.provideLibrary().collect { response ->
                // Offline: keep the saved library instead of replacing it with a
                // spinner/error, so downloads stay reachable after a restart (#51).
                if (response !is Response.Success && _entries.value is Response.Success) return@collect
                // Nothing saved yet and no network: offer just the downloads (not cached).
                if (response is Response.Error) {
                    _entries.value = Response.Success(listOf(com.azeitao.vinyuimusic.data.api.Api.DOWNLOADED_ENTRY))
                    return@collect
                }
                _entries.value = response
                if (response is Response.Success) cacheLibraryEntries(context, response.data)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Same offline fallback as an Error emission above.
            if (_entries.value !is Response.Success) {
                _entries.value = Response.Success(listOf(com.azeitao.vinyuimusic.data.api.Api.DOWNLOADED_ENTRY))
            }
        }
    }

    private fun loadFollowedArtists() = viewModelScope.launch(Dispatchers.IO) {
        val cachedArtists = getCachedFollowedArtists(context)
        if (cachedArtists.isNotEmpty() && _followedArtists.value.isEmpty()) {
            _followedArtists.value = cachedArtists
        }
        val artists = runCatching { repository.provideFollowedArtists() }.getOrElse { emptyList() }
        _followedArtists.value = artists
        if (artists.isNotEmpty()) cacheFollowedArtists(context, artists)
    }

    private fun loadAccount() = viewModelScope.launch(Dispatchers.IO) {
        try {
            repository.provideAccount().collect { _account.value = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _account.value = Response.Error(e.message ?: "Failed to load account")
        }
    }
}
