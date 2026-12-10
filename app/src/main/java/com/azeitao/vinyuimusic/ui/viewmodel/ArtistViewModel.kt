package com.azeitao.vinyuimusic.ui.viewmodel

import androidx.compose.runtime.State
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.azeitao.vinyuimusic.data.api.Response
import com.azeitao.vinyuimusic.data.entity.ArtistOverviewModel
import com.azeitao.vinyuimusic.data.entity.ArtistsModel
import com.azeitao.vinyuimusic.data.entity.SongsModel
import com.azeitao.vinyuimusic.di.CurrentSongState
import com.azeitao.vinyuimusic.ui.repository.AppRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ArtistViewModel @Inject constructor(private val repository: AppRepository, private val currentSongState: CurrentSongState) : ViewModel() {

    val currentSongPlayingState: State<Boolean> get() = currentSongState.playingState
    val currentSongId: State<Int> get() = currentSongState.songId


    private val _songs : MutableStateFlow<Response<List<SongsModel>>> = MutableStateFlow(Response.Loading())
    val songs : StateFlow<Response<List<SongsModel>>> = _songs

    private val _artists : MutableStateFlow<Response<List<ArtistsModel>>> = MutableStateFlow(Response.Loading())
    val artists : StateFlow<Response<List<ArtistsModel>>> = _artists

    private val _overview : MutableStateFlow<Response<ArtistOverviewModel>> = MutableStateFlow(Response.Loading())
    val overview : StateFlow<Response<ArtistOverviewModel>> = _overview

    fun updateQueue(songs: List<SongsModel>) = currentSongState.updateQueue(songs)

    fun updateSongState(coverUri: String, title: String, singer: String, playingState: Boolean, songId :Int, songIndex : Int = 0, album : String = "") {
        currentSongState.updateSongState(coverUri, title, singer, playingState, songId, songIndex, album)
    }

    val likeState = currentSongState.likeState

    fun updateLikeState(likeState : Boolean){
        currentSongState.updateLikeState(likeState)
    }

    private var loadedArtist: String? = null

    // Ids of artists the user follows on Spotify, so the Follow button reflects
    // the real account state (not just follows made from this app).
    private val _followedArtistIds: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet())
    val followedArtistIds: StateFlow<Set<String>> = _followedArtistIds

    init {
        fetchArtists()
        viewModelScope.launch(Dispatchers.IO) {
            val ids = runCatching { repository.provideFollowedArtists() }
                .getOrElse { emptyList() }
                .mapNotNull { it.id.ifBlank { null } }
                .toSet()
            _followedArtistIds.value = ids
        }
    }

    // Loads this artist's top tracks (GraphQL, not rate-limited). Called by the
    // screen with the artist name it was opened for.
    fun loadArtistSongs(artistName: String) {
        if (loadedArtist == artistName) return
        loadedArtist = artistName
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.provideArtistSongs(artistName).collect { songs ->
                    _songs.value = songs
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _songs.value = Response.Error(e.message ?: "Failed to load artist tracks")
            }
        }
    }

    private var loadedOverview: String? = null

    // Loads the full Spotify-style artist page (header, monthly listeners, bio,
    // popular tracks, discography, related artists) in one GQL round-trip.
    // Passing the exact Spotify artist id avoids the fuzzy name search.
    fun loadArtistOverview(artistName: String, artistId: String = "") {
        val key = artistId.ifBlank { artistName }
        if (loadedOverview == key) return
        loadedOverview = key
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.provideArtistOverview(artistName, artistId).collect { overview ->
                    _overview.value = overview
                    // Keep the legacy songs flow in sync (popular tracks) so any
                    // other consumer and the play/queue helpers still work.
                    if (overview is Response.Success) {
                        _songs.value = Response.Success(overview.data.topTracks.map { it.song })
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _overview.value = Response.Error(e.message ?: "Failed to load artist")
            }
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
}