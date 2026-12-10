package com.azeitao.vinyuimusic.ui.screens

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.azeitao.vinyuimusic.R
import com.azeitao.vinyuimusic.data.api.Api
import com.azeitao.vinyuimusic.data.api.Response
import com.azeitao.vinyuimusic.data.entity.SongsModel
import com.azeitao.vinyuimusic.data.local.TagIO
import com.azeitao.vinyuimusic.data.preferences.updateLocalTrack
import com.azeitao.vinyuimusic.ui.theme.AppPalette
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Editor de tags/capa de uma faixa local.
 *
 * Fluxo: edita os campos → busca no Spotify (a mesma busca da tela de busca do
 * app) → escolhe um resultado (preenche tudo + a capa) → Salvar.
 *
 * Metadados gravados no arquivo:
 *   MP3  → TIT2/TPE1/TALB/TPE2/TCON/TYER/TRCK/TPOS/TSRC + APIC
 *   FLAC → TITLE/ARTIST/ALBUM/ALBUMARTIST/GENRE/DATE/TRACKNUMBER/DISCNUMBER/ISRC
 *          + bloco PICTURE
 *   M4A  → ©nam/©ART/©alb/aART/©gen/©day/trkn + covr
 *
 * Ao salvar, o usuário escolhe COMO (3 caminhos, do mais seguro ao mais
 * arriscado):
 *   1. Só neste app   — metadados no JSON local; arquivo intacto; zero risco.
 *   2. Cópia com tags — grava um arquivo novo em Música/Spotui com as tags de
 *                       verdade; original intacto.
 *   3. No arquivo     — grava no próprio arquivo, com backup automático
 *                       (.tagbak) e verificação (com restauração se falhar).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
fun TagEditorSheet(
    song: SongsModel,
    onDismiss: () -> Unit,
    onSaved: (meta: TagIO.TagMeta, coverUrl: String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.singer) }
    var album by remember { mutableStateOf(song.album) }
    var coverUrl by remember { mutableStateOf(song.coverUri) }
    // metadados completos
    var year by remember { mutableStateOf(song.year) }
    var trackNumber by remember { mutableStateOf(if (song.trackNumber > 0) song.trackNumber.toString() else "") }
    var discNumber by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf(song.genre) }
    var albumArtist by remember { mutableStateOf(song.albumArtist) }
    var isrc by remember { mutableStateOf(song.isrc) }
    var showMore by remember { mutableStateOf(false) }

    var results by remember { mutableStateOf(listOf<SongsModel>()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showHow by remember { mutableStateOf(false) }
    var showRisk by remember { mutableStateOf(false) }
    var makeBackup by remember { mutableStateOf(true) }
    var resolving by remember { mutableStateOf(true) }
    var fullAccess by remember { mutableStateOf(TagIO.hasFullStorageAccess(context)) }

    // Fonte real para gravar: caminho direto ou (fallback) cópia no cache lida
    // pela URI SAF. Pode demorar em arquivos grandes.
    var srcFile by remember(song.url) { mutableStateOf<File?>(null) }
    val directFile = remember(song.url) { TagIO.filePathFromUri(song.url) }
    LaunchedEffect(song.url) {
        resolving = true
        srcFile = withContext(Dispatchers.IO) { TagIO.resolveSource(context, song.url) }
        resolving = false
    }

    val canDirect = directFile != null && (fullAccess || TagIO.canWriteInPlace(directFile))

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    fun currentMeta() = TagIO.TagMeta(
        title.trim(),
        artist.trim(),
        album.trim(),
        trackNumber.trim().toIntOrNull() ?: 0,
        discNumber.trim().toIntOrNull() ?: 0,
        year.trim(),
        albumArtist.trim(),
        genre.trim(),
        isrc.trim(),
    )

    fun finishOk(msg: String) {
        TagIO.cleanupTempSource(srcFile)
        onSaved(currentMeta(), coverUrl.trim())
        toast(msg)
        onDismiss()
    }

    fun fail(msg: String) {
        busy = false
        status = msg
        toast(msg)
    }

    /** Caminho 1 — só no app. */
    fun saveAppOnly() {
        busy = true
        status = "Salvando no app…"
        scope.launch {
            withContext(Dispatchers.IO) {
                val m = currentMeta()
                updateLocalTrack(
                    context,
                    song.url,
                    m.title,
                    m.artist,
                    m.album,
                    coverUrl.trim().ifBlank { null },
                    m.year,
                    m.trackNumber,
                    m.albumArtist,
                    m.genre,
                    m.isrc,
                )
            }
            finishOk("Tags salvas no app")
        }
    }

    /** Caminho 2 — cópia com tags em Música/Spotui. */
    fun saveCopy() {
        val src = srcFile
        if (src == null) {
            fail("Arquivo original não acessível")
            return
        }
        busy = true
        scope.launch {
            val ext = src.extension.ifBlank { "flac" }
            val tmp = File(context.cacheDir, "tagcopy_${System.currentTimeMillis()}.$ext")
            val r = TagIO.saveCopy(src, tmp, currentMeta(), coverUrl.trim()) { status = it }
            if (r.isFailure) {
                tmp.delete()
                fail("Falha ao salvar cópia: ${r.exceptionOrNull()?.message ?: "erro"}")
                return@launch
            }
            val name = "${sanitize(song.singer)} - ${sanitize(title)}.$ext"
            val dest = insertIntoMusic(context, name, ext, tmp)
            tmp.delete()
            busy = false
            if (dest == null) fail("Não foi possível criar a cópia em Música/Spotui")
            else finishOk("Cópia salva em Música/Spotui: $name")
        }
    }

    /** Caminho 3a — escrita direta no arquivo (acesso total concedido). */
    fun saveDirect() {
        val path = directFile?.absolutePath
        if (path == null) {
            fail("Arquivo original não acessível")
            return
        }
        busy = true
        scope.launch {
            val r = TagIO.saveInPlace(path, currentMeta(), coverUrl.trim(), makeBackup) { status = it }
            if (r.isFailure) {
                fail("Falha ao gravar no arquivo: ${r.exceptionOrNull()?.message ?: "erro"}")
                return@launch
            }
            val m = currentMeta()
            withContext(Dispatchers.IO) {
                updateLocalTrack(
                    context, song.url, m.title, m.artist, m.album,
                    coverUrl.trim().ifBlank { null }, m.year, m.trackNumber,
                    m.albumArtist, m.genre, m.isrc,
                )
            }
            finishOk("Tags gravadas no arquivo")
        }
    }

    /** Caminho 3b — escreve pela URI SAF escolhida pelo usuário. */
    fun saveViaUri(uri: Uri) {
        val src = srcFile
        if (src == null) {
            fail("Não foi possível ler o arquivo original")
            return
        }
        busy = true
        status = "Gravando no arquivo…"
        scope.launch {
            val r = TagIO.saveToUri(context, uri, src, currentMeta(), coverUrl.trim()) { status = it }
            if (r.isFailure) {
                fail("Falha ao gravar no arquivo: ${r.exceptionOrNull()?.message ?: "erro"}")
                return@launch
            }
            val m = currentMeta()
            withContext(Dispatchers.IO) {
                updateLocalTrack(
                    context, song.url, m.title, m.artist, m.album,
                    coverUrl.trim().ifBlank { null }, m.year, m.trackNumber,
                    m.albumArtist, m.genre, m.isrc,
                )
            }
            finishOk("Tags gravadas no arquivo")
        }
    }

    // SAF picker para conceder escrita (quando não há acesso total).
    val safLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri == null) fail("Gravação cancelada") else saveViaUri(uri) }

    // Tela de "Acesso a todos os arquivos" — ao voltar, reavaliamos a permissão.
    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { fullAccess = TagIO.hasFullStorageAccess(context) }

    fun runSearch() {
        val q = "${title.trim()} ${artist.trim()}".trim().ifBlank { artist.trim() }
        if (q.isBlank()) {
            searchError = "Preencha título ou artista para buscar"
            return
        }
        searching = true
        searchError = ""
        scope.launch {
            Api(context).searchTracks(q).collect { r ->
                when (r) {
                    is Response.Success -> {
                        results = r.data
                        searching = false
                        if (r.data.isEmpty()) searchError = "Nenhum resultado para \"$q\""
                    }
                    is Response.Error -> {
                        searchError = r.error
                        searching = false
                    }
                    is Response.Loading -> {}
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1A1A1A),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            // ── cabeçalho ──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tagedit_title),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (busy || resolving) CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = AppPalette,
                    strokeWidth = 2.dp,
                )
                Text(
                    stringResource(R.string.tagedit_close),
                    color = Color(0xFFB3B3B3),
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !busy) { onDismiss() }
                        .padding(6.dp),
                )
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(status, color = Color(0xFFB3B3B3), fontSize = 12.sp)
            }
            Spacer(Modifier.height(12.dp))

            // ── capa atual + permissão ──
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlideImage(
                    modifier = Modifier.size(84.dp).clip(RoundedCornerShape(6.dp)),
                    model = coverUrl,
                    contentScale = ContentScale.Crop,
                    contentDescription = "",
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.tagedit_local_origin),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            resolving -> "…"
                            canDirect -> stringResource(R.string.tagedit_can_write)
                            else -> stringResource(R.string.tagedit_needs_picker)
                        },
                        color = if (canDirect) AppPalette else Color(0xFFFFB300),
                        fontSize = 11.sp,
                    )
                    Text(
                        srcFile?.name ?: song.url,
                        color = Color(0xFF777777),
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            // Botão de permissão total: evita ter que reescolher o arquivo.
            if (!fullAccess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Text(
                    stringResource(R.string.tagedit_grant_access),
                    color = AppPalette,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF252525))
                        .clickable { TagIO.requestFullStorageAccess(context) { settingsLauncher.launch(it) } }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
                Spacer(Modifier.height(10.dp))
            }

            // ── campos principais ──
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                enabled = !busy,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                label = { Text(stringResource(R.string.tagedit_title_field), color = Color(0xFFB3B3B3)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = artist,
                onValueChange = { artist = it },
                enabled = !busy,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                label = { Text(stringResource(R.string.tagedit_artist_field), color = Color(0xFFB3B3B3)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = album,
                onValueChange = { album = it },
                enabled = !busy,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                label = { Text(stringResource(R.string.tagedit_album_field), color = Color(0xFFB3B3B3)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))

            // ── mais informações (recolhível) ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showMore = !showMore }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (showMore) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Color(0xFFB3B3B3),
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.tagedit_more),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (showMore) {
                OutlinedTextField(
                    value = year,
                    onValueChange = { year = it },
                    enabled = !busy,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    label = { Text(stringResource(R.string.tagedit_year), color = Color(0xFFB3B3B3)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = trackNumber,
                        onValueChange = { trackNumber = it.filter { c -> c.isDigit() }.take(3) },
                        enabled = !busy,
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                        label = { Text(stringResource(R.string.tagedit_track_no), color = Color(0xFFB3B3B3)) },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = discNumber,
                        onValueChange = { discNumber = it.filter { c -> c.isDigit() }.take(2) },
                        enabled = !busy,
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                        label = { Text(stringResource(R.string.tagedit_disc_no), color = Color(0xFFB3B3B3)) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    enabled = !busy,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    label = { Text(stringResource(R.string.tagedit_genre), color = Color(0xFFB3B3B3)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = albumArtist,
                    onValueChange = { albumArtist = it },
                    enabled = !busy,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    label = { Text(stringResource(R.string.tagedit_album_artist), color = Color(0xFFB3B3B3)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = isrc,
                    onValueChange = { isrc = it },
                    enabled = !busy,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    label = { Text(stringResource(R.string.tagedit_isrc), color = Color(0xFFB3B3B3)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "A busca do Spotify preenche ano, nº da faixa, artista do álbum e ISRC automaticamente. " +
                        "Gênero o Spotify não devolve na busca — preencha à mão se quiser.",
                    color = Color(0xFF777777),
                    fontSize = 10.sp,
                )
            }
            Spacer(Modifier.height(12.dp))

            // ── busca + salvar ──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { runSearch() },
                    enabled = !busy && !searching && !resolving,
                    colors = ButtonDefaults.buttonColors(containerColor = AppPalette),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(if (searching) R.string.tagedit_search else R.string.tagedit_search), color = Color.White, fontSize = 14.sp)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { showHow = true },
                    enabled = !busy && !resolving && title.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2A2A)),
                ) { Text(stringResource(R.string.tagedit_save), color = Color.White, fontSize = 14.sp) }
            }
            if (searching) {
                Spacer(Modifier.height(10.dp))
                CircularProgressIndicator(Modifier.size(18.dp), color = AppPalette, strokeWidth = 2.dp)
            }
            if (searchError.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(searchError, color = Color(0xFFE57373), fontSize = 12.sp)
            }

            // ── resultados ──
            if (results.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.tagedit_pick_result), color = Color(0xFFB3B3B3), fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    items(results) { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    title = r.title
                                    artist = r.singer
                                    album = r.album
                                    coverUrl = r.coverUri
                                    if (r.trackNumber > 0) trackNumber = r.trackNumber.toString()
                                    if (r.year.isNotBlank()) year = r.year
                                    if (r.albumArtist.isNotBlank()) albumArtist = r.albumArtist
                                    if (r.isrc.isNotBlank()) isrc = r.isrc
                                }
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlideImage(
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
                                model = r.coverUri,
                                contentScale = ContentScale.Crop,
                                contentDescription = "",
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    r.title,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${r.singer} · ${r.album}".trim().trimEnd('·', ' '),
                                    color = Color(0xFFB3B3B3),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ── diálogo 1: como salvar ──
    if (showHow) {
        AlertDialog(
            onDismissRequest = { showHow = false },
            containerColor = Color(0xFF1A1A1A),
            title = { Text(stringResource(R.string.tagedit_how_title), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    DialogOption(
                        title = stringResource(R.string.tagedit_how_app),
                        subtitle = stringResource(R.string.tagedit_how_app_sub),
                        tint = AppPalette,
                    ) { showHow = false; saveAppOnly() }
                    DialogOption(
                        title = stringResource(R.string.tagedit_how_copy),
                        subtitle = stringResource(R.string.tagedit_how_copy_sub),
                        tint = Color.White,
                    ) { showHow = false; saveCopy() }
                    DialogOption(
                        title = stringResource(R.string.tagedit_how_file),
                        subtitle = stringResource(R.string.tagedit_how_file_sub),
                        tint = Color(0xFFE57373),
                    ) { showHow = false; showRisk = true }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHow = false }) {
                    Text("Cancelar", color = Color(0xFFB3B3B3))
                }
            },
        )
    }

    // ── diálogo 2: aviso de risco ──
    if (showRisk) {
        AlertDialog(
            onDismissRequest = { showRisk = false },
            containerColor = Color(0xFF1A1A1A),
            title = { Text(stringResource(R.string.tagedit_risk_title), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "Se o app fechar no meio da gravação, o arquivo pode corromper.\n\n" +
                            "O app protege: grava num arquivo temporário, VERIFICA o resultado " +
                            "relendo as tags e só então substitui o original.",
                        color = Color(0xFFCCCCCC),
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = makeBackup,
                            onCheckedChange = { makeBackup = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = AppPalette,
                                uncheckedColor = Color(0xFF777777),
                            ),
                        )
                        Text("Manter backup automático (.tagbak)", color = Color.White, fontSize = 13.sp)
                    }
                    if (canDirect) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Permissão de escrita OK — grava direto, sem escolher o arquivo de novo.",
                            color = AppPalette,
                            fontSize = 12.sp,
                        )
                    } else {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "O app não tem permissão de escrita neste arquivo. A forma mais fácil: " +
                                "liberar \"Acesso a todos os arquivos\" (grava sem escolher de novo). " +
                                "Ou toque em \"Entendi, salvar\" e escolha o MESMO arquivo no seletor.",
                            color = Color(0xFFFFB300),
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Liberar acesso a todos os arquivos",
                            color = AppPalette,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showRisk = false
                                    TagIO.requestFullStorageAccess(context) { settingsLauncher.launch(it) }
                                }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showRisk = false
                    if (canDirect) saveDirect() else safLauncher.launch(arrayOf("audio/*"))
                }) {
                    Text("Entendi, salvar", color = Color(0xFFE57373), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRisk = false }) {
                    Text("Cancelar", color = Color(0xFFB3B3B3))
                }
            },
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun DialogOption(
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Text(title, color = tint, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = Color(0xFF999999), fontSize = 11.sp)
    }
}

private fun sanitize(s: String): String =
    s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "desconhecido" }

/** Insere [src] em Música/Spotui pelo MediaStore e devolve a uri criada. */
private fun insertIntoMusic(context: android.content.Context, name: String, ext: String, src: File): Uri? {
    val mime = when (ext.lowercase()) {
        "flac" -> "audio/flac"
        "m4a", "mp4" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        else -> "audio/*"
    }
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_MUSIC}/Spotui")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching null
            resolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
            uri
        } else {
            val dir = File(
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC),
                "Spotui",
            ).apply { mkdirs() }
            val dest = File(dir, name)
            src.copyTo(dest, overwrite = true)
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.files",
                dest,
            )
        }
    }.getOrNull()
}