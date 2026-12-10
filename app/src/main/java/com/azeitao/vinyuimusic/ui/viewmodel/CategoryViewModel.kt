package com.azeitao.vinyuimusic.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.azeitao.vinyuimusic.data.api.Response
import com.azeitao.vinyuimusic.data.entity.LibraryEntry
import com.azeitao.vinyuimusic.ui.repository.AppRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CategoryViewModel @Inject constructor(private val repository: AppRepository) : ViewModel() {

    private val _playlists: MutableStateFlow<Response<List<LibraryEntry>>> = MutableStateFlow(Response.Loading())
    val playlists: StateFlow<Response<List<LibraryEntry>>> = _playlists

    private var genreKey: String? = null

    fun load(genre: String) {
        if (genreKey == genre) return
        genreKey = genre
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.provideCategoryPlaylists(genre).collect { _playlists.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _playlists.value = Response.Error(e.message ?: "Failed to load category")
            }
        }
    }
}
