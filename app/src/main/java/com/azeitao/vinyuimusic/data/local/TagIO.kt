package com.azeitao.vinyuimusic.data.local

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Gravador de tags REAIS no arquivo de áudio:
 *  - MP3  → tag ID3v2.3 (TIT2/TPE1/TALB + APIC)
 *  - FLAC → VORBIS_COMMENT (TITLE/ARTIST/ALBUM) + bloco PICTURE
 *  - M4A  → moov/udta/meta/ilst (©nam/©ART/©alb + covr), com correção dos
 *           offsets de amostra (stco/co64) quando o moov muda de tamanho.
 *
 * Regras de segurança usadas pelo editor:
 *  1. grava sempre num arquivo temporário;
 *  2. VERIFICA o temporário relendo as tags;
 *  3. só então substitui o original, mantendo backup `<arquivo>.tagbak`;
 *  4. se a verificação final falhar, restaura o backup.
 *
 * Nunca lança para a UI: toda operação devolve [Result].
 */
object TagIO {

    data class TagMeta(
        val title: String,
        val artist: String,
        val album: String,
        val trackNumber: Int = 0,
        val discNumber: Int = 0,
        val year: String = "",
        val albumArtist: String = "",
        val genre: String = "",
        val isrc: String = "",
    )

    enum class Format { MP3, FLAC, M4A, OPUS, UNKNOWN }

    private val ISO = Charsets.ISO_8859_1

    fun formatOf(name: String): Format = when (name.substringAfterLast('.', "").lowercase()) {
        "mp3" -> Format.MP3
        "flac" -> Format.FLAC
        "m4a", "m4b", "mp4" -> Format.M4A
        "opus", "ogg" -> Format.OPUS
        else -> Format.UNKNOWN
    }

    /**
     * Caminho real do arquivo a partir da uri SAF guardada no app.
     * (`content://com.android.externalstorage.documents/document/primary:Music/x.mp3`
     *  → `/storage/emulated/0/Music/x.mp3`).
     *
     * ATENÇÃO: a uri guardada no JSON vem PERCENT-ENCODADA
     * (`primary%3AMusic%2Fx.mp3`) — sem [Uri.decode] o `:` nunca aparece e a
     * resolução falha. Também aceita caminho puro (`/storage/emulated/0/...`).
     */
    fun filePathFromUri(uriString: String): File? = runCatching {
        if (uriString.startsWith("/")) return@runCatching File(uriString).takeIf { it.exists() }
        val doc = Uri.decode(Uri.parse(uriString).lastPathSegment) ?: return@runCatching null
        if (!doc.contains(":")) return@runCatching null
        val volume = doc.substringBefore(":")
        val rel = doc.substringAfter(":")
        if (volume.equals("primary", true)) {
            val base = android.os.Environment.getExternalStorageDirectory()?.absolutePath
                ?: "/storage/emulated/0"
            File("$base/$rel")
        } else null
    }.getOrNull()

    /**
     * Arquivo-fonte para gravar tags: primeiro tenta o caminho direto; se não
     * resolver (volume não-primary, outro provedor, caminho inacessível), copia
     * o conteúdo da uri SAF para o cache — assim "cópia com tags" e o diálogo
     * SAF funcionam em qualquer caso.
     */
    suspend fun resolveSource(context: Context, url: String): File? = withContext(Dispatchers.IO) {
        filePathFromUri(url)?.takeIf { it.canRead() && it.length() > 0 }?.let { return@withContext it }
        if (!url.startsWith("content://")) return@withContext null
        runCatching {
            val uri = Uri.parse(url)
            val name = Uri.decode(uri.lastPathSegment ?: "")
            val ext = name.substringAfterLast('.', "").ifBlank { "mp3" }
            val tmp = File(context.cacheDir, "tagsrc_${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { inp ->
                tmp.outputStream().use { inp.copyTo(it) }
            } ?: return@runCatching null
            tmp.takeIf { it.length() > 0 }
        }.getOrNull()
    }

    /** Apaga o temporário de cache criado por [resolveSource], se for o caso. */
    fun cleanupTempSource(file: File?) {
        if (file != null && file.name.startsWith("tagsrc_")) file.delete()
    }

    fun canWriteInPlace(file: File): Boolean = file.exists() && file.canWrite()

    /**
     * Acesso total ao armazenamento ("Todos os arquivos", Android 11+). Sem ele,
     * o app não substitui arquivos em /storage/emulated/0 — só via URI SAF com
     * permissão de escrita (o usuário reescolhendo o arquivo).
     */
    fun hasFullStorageAccess(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    /** Abre a tela do sistema para conceder o acesso total. */
    fun requestFullStorageAccess(context: Context, launch: (android.content.Intent) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            launch(
                android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        }.getOrElse {
            launch(
                android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            )
        }
    }

    /** Baixa os bytes da capa (máx. 8 MB). Devolve null em falha. */
    suspend fun downloadCover(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
                instanceFollowRedirects = true
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            conn.disconnect()
            if (bytes.size > 8 * 1024 * 1024) error("capa maior que 8MB")
            bytes
        }.getOrNull()
    }

    private fun imageMime(b: ByteArray): String? = when {
        b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte() -> "image/jpeg"
        b.size >= 8 && b[0] == 0x89.toByte() && b[1] == 0x50.toByte() && b[2] == 0x4E.toByte() -> "image/png"
        else -> null
    }

    // ─────────────────────────────────────────────────────────────────────
    // API principal
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Escreve as tags (+capa) de [srcFile] para o stream [out]. O stream recebe
     * o arquivo completo (tag + áudio). Usado por todos os caminhos de salvamento.
     */
    suspend fun tagTo(
        srcFile: File,
        out: OutputStream,
        meta: TagMeta,
        coverUrl: String,
        onProgress: (String) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val format = formatOf(srcFile.name)
            if (format == Format.UNKNOWN) error("formato não suportado: ${srcFile.extension}")
            val img = if (coverUrl.isNotBlank()) {
                onProgress("Baixando capa…")
                val bytes = downloadCover(coverUrl) ?: error("não foi possível baixar a capa")
                val mime = imageMime(bytes) ?: error("capa em formato desconhecido")
                Img(mime, bytes)
            } else null
            onProgress("Gravando tags ${format.name}…")
            when (format) {
                Format.MP3 -> writeMp3(srcFile, out, meta, img)
                Format.FLAC -> writeFlac(srcFile, out, meta, img)
                Format.M4A -> writeM4a(srcFile, out, meta, img)
                Format.OPUS -> writeOgg(srcFile, out, meta, img)
                Format.UNKNOWN -> error("formato não suportado")
            }
            out.flush()
            Unit
        }
    }

    /** Relê um arquivo e confere se as tags que pedimos estão lá. null = ok. */
    fun verifyTaggedFile(file: File, meta: TagMeta, expectImg: Boolean): String? = runCatching {
        when (formatOf(file.name)) {
            Format.MP3 -> verifyMp3(file, meta, expectImg)
            Format.FLAC -> verifyFlac(file, meta, expectImg)
            Format.M4A -> verifyM4a(file, meta, expectImg)
            Format.OPUS -> verifyOgg(file, meta, expectImg)
            Format.UNKNOWN -> "formato desconhecido"
        }
    }.getOrElse { "erro ao verificar: ${it.message}" }

    // ─────────────────────────────────────────────────────────────────────
    // Caminhos de salvamento
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Salva no PRÓPRIO arquivo: grava temporário ao lado, verifica, faz backup
     * `.tagbak` e substitui. Se qualquer etapa falhar, o original volta do backup.
     */
    suspend fun saveInPlace(
        path: String,
        meta: TagMeta,
        coverUrl: String,
        makeBackup: Boolean = true,
        onProgress: (String) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(path)
            val format = formatOf(src.name)
            require(format != Format.UNKNOWN) { "formato não suportado: ${src.extension}" }
            val dir = src.parentFile ?: error("pasta do arquivo indisponível")
            val tmp = File(dir, ".tagged_${System.currentTimeMillis()}.tmp")
            tagTo(src, FileOutputStream(tmp), meta, coverUrl, onProgress).getOrElse { throw it }

            var backup: File? = null
            if (makeBackup) {
                val bak = File(src.absolutePath + ".tagbak")
                runCatching { src.copyTo(bak, overwrite = true) }
                // Só considera backup se a cópia ficou idêntica ao original.
                if (bak.exists() && bak.length() == src.length()) backup = bak
            }

            try {
                if (!tmp.renameTo(src)) {
                    tmp.copyTo(src, overwrite = true)
                    tmp.delete()
                }
            } catch (e: Throwable) {
                backup?.takeIf { it.exists() }?.copyTo(src, overwrite = true)
                tmp.delete()
                throw e
            }

            val problem = verifyTaggedFile(src, meta, coverUrl.isNotBlank())
            if (problem != null) {
                val restored = backup?.takeIf { it.exists() }?.copyTo(src, overwrite = true) != null
                error(
                    if (restored) "verificação falhou ($problem) — arquivo restaurado do backup"
                    else "verificação falhou ($problem)",
                )
            }
            Unit
        }
    }

    /**
     * Salva num arquivo NOVO (cópia): original intacto, sem risco.
     * [destFile] precisa estar numa pasta gravável pelo app.
     */
    suspend fun saveCopy(
        srcFile: File,
        destFile: File,
        meta: TagMeta,
        coverUrl: String,
        onProgress: (String) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            tagTo(srcFile, FileOutputStream(destFile), meta, coverUrl, onProgress).getOrElse { throw it }
            val problem = verifyTaggedFile(destFile, meta, coverUrl.isNotBlank())
            if (problem != null) {
                destFile.delete()
                error("verificação falhou: $problem")
            }
            Unit
        }
    }

    /**
     * Salva direto numa uri SAF com permissão de ESCRITA (o usuário concede
     * escolhendo o arquivo de novo). Mantém backup dos bytes originais no cache
     * e restaura se a verificação falhar.
     */
    suspend fun saveToUri(
        context: Context,
        uri: Uri,
        srcFile: File,
        meta: TagMeta,
        coverUrl: String,
        onProgress: (String) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(context.cacheDir, "tagged_${System.currentTimeMillis()}")
            tagTo(srcFile, FileOutputStream(tmp), meta, coverUrl, onProgress).getOrElse { throw it }
            val backup = File(context.cacheDir, "orig_${System.currentTimeMillis()}.bak")
            srcFile.copyTo(backup, overwrite = true)

            val restore = {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "w")
                        ?.use { it.write(backup.readBytes()) }
                }
                Unit
            }

            try {
                context.contentResolver.openOutputStream(uri, "w")?.use { it.write(tmp.readBytes()) }
                    ?: error("não foi possível abrir o arquivo para escrita")
            } catch (e: Throwable) {
                restore()
                tmp.delete(); backup.delete()
                throw e
            }

            // relê pela uri e confere
            val check = File(context.cacheDir, "check_${System.currentTimeMillis()}")
            context.contentResolver.openInputStream(uri)?.use { inp ->
                check.outputStream().use { inp.copyTo(it) }
            } ?: run { tmp.delete(); backup.delete(); error("não foi possível reler o arquivo") }

            val problem = verifyTaggedFile(check, meta, coverUrl.isNotBlank())
            check.delete(); tmp.delete()
            if (problem != null) {
                restore()
                backup.delete()
                error("verificação falhou ($problem) — arquivo restaurado")
            }
            backup.delete()
            Unit
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // MP3 — ID3v2.3
    // ─────────────────────────────────────────────────────────────────────

    private class Img(val mime: String, val data: ByteArray)

    private fun be32(v: Int): ByteArray = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
    )

    private fun le32(v: Int): ByteArray = byteArrayOf(
        v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte(),
    )

    private fun beInt(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun leInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun beLong(b: ByteArray, o: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (b[o + i].toLong() and 0xFF)
        return v
    }

    private fun writeBe32(b: ByteArray, o: Int, v: Int) {
        for (i in 0 until 4) b[o + i] = ((v ushr (24 - 8 * i)) and 0xFF).toByte()
    }

    private fun writeBe64(b: ByteArray, o: Int, v: Long) {
        for (i in 0 until 8) b[o + i] = ((v ushr (56 - 8 * i)) and 0xFF).toByte()
    }

    private fun syncSafe(v: Int): ByteArray = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte(),
    )

    /** Bytes de texto 8-bit até o terminador NUL. */
    private fun untilZero(b: ByteArray): ByteArray {
        var i = 0
        while (i < b.size && b[i] != 0.toByte()) i++
        return b.copyOfRange(0, i)
    }

    /**
     * Decodifica o conteúdo de um frame de texto ID3.
     *
     * ATENÇÃO: em UTF-16LE todo caractere ASCII termina em 0x00 — remover
     * "NULs do final" come a última letra do texto. O terminador é procurado
     * como par de zeros (UTF-16) ou zero único (8-bit).
     */
    private fun decodeId3Text(c: ByteArray): String {
        if (c.isEmpty()) return ""
        val body = c.copyOfRange(1, c.size)
        return when (c[0].toInt()) {
            1 -> {
                val le = body.size >= 2 && body[0] == 0xFF.toByte() && body[1] == 0xFE.toByte()
                val be = body.size >= 2 && body[0] == 0xFE.toByte() && body[1] == 0xFF.toByte()
                val text = if (le || be) body.copyOfRange(2, body.size) else body
                var end = text.size - (text.size % 2)
                var i = 0
                while (i + 1 < end) {
                    if (text[i] == 0.toByte() && text[i + 1] == 0.toByte()) { end = i; break }
                    i += 2
                }
                val slice = text.copyOfRange(0, end)
                if (be) String(slice, Charsets.UTF_16BE) else String(slice, Charsets.UTF_16LE)
            }
            2 -> String(untilZero(body), Charsets.UTF_16BE)
            3 -> String(untilZero(body), Charsets.UTF_8)
            else -> String(untilZero(body), ISO)
        }
    }

    private fun id3TextFrame(id: String, text: String): ByteArray {
        val content = byteArrayOf(1) + byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            text.toByteArray(Charsets.UTF_16LE) + byteArrayOf(0, 0)
        return id3Frame(id, content)
    }

    private fun id3Frame(id: String, content: ByteArray): ByteArray =
        id.toByteArray(ISO) + be32(content.size) + byteArrayOf(0, 0) + content

    private fun apicFrame(img: Img): ByteArray {
        val content = byteArrayOf(0) + img.mime.toByteArray(ISO) + byteArrayOf(0) +
            byteArrayOf(3) + byteArrayOf(0) + img.data
        return id3Frame("APIC", content)
    }

    
    private fun writeMp3(src: File, out: OutputStream, meta: TagMeta, img: Img?) {
        val frames = ByteArrayOutputStream()
        if (meta.title.isNotBlank()) frames.write(id3TextFrame("TIT2", meta.title))
        if (meta.artist.isNotBlank()) frames.write(id3TextFrame("TPE1", meta.artist))
        if (meta.album.isNotBlank()) frames.write(id3TextFrame("TALB", meta.album))
        if (meta.year.isNotBlank()) frames.write(id3TextFrame("TYER", meta.year))
        if (meta.trackNumber > 0) frames.write(id3TextFrame("TRCK", meta.trackNumber.toString()))
        if (meta.discNumber > 0) frames.write(id3TextFrame("TPOS", meta.discNumber.toString()))
        if (meta.genre.isNotBlank()) frames.write(id3TextFrame("TCON", meta.genre))
        if (meta.albumArtist.isNotBlank()) frames.write(id3TextFrame("TPE2", meta.albumArtist))
        if (meta.isrc.isNotBlank()) frames.write(id3TextFrame("TSRC", meta.isrc))
        if (img != null) frames.write(apicFrame(img))
        val frameBytes = frames.toByteArray()
        out.write("ID3".toByteArray(ISO) + byteArrayOf(3, 0, 0) + syncSafe(frameBytes.size) + frameBytes)

        RandomAccessFile(src, "r").use { raf ->
            val header = ByteArray(10)
            raf.readFully(header)
            var audioStart = 0L
            if (String(header, 0, 3, ISO) == "ID3") {
                val s = ((header[6].toInt() and 0x7F) shl 21) or ((header[7].toInt() and 0x7F) shl 14) or
                    ((header[8].toInt() and 0x7F) shl 7) or (header[9].toInt() and 0x7F)
                audioStart = 10L + s
            }
            copyFrom(raf, audioStart, out, raf.length() - audioStart)
        }
    }

    private fun verifyMp3(file: File, meta: TagMeta, expectImg: Boolean): String? {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(10)
            raf.readFully(header)
            if (String(header, 0, 3, ISO) != "ID3") return "tag ID3 ausente"
            val s = ((header[6].toInt() and 0x7F) shl 21) or ((header[7].toInt() and 0x7F) shl 14) or
                ((header[8].toInt() and 0x7F) shl 7) or (header[9].toInt() and 0x7F)
            val tag = ByteArray(s)
            raf.readFully(tag)
            val texts = HashMap<String, String>()
            var hasApic = false
            var p = 0
            while (p + 10 <= tag.size) {
                val id = String(tag, p, 4, ISO)
                if (id.isEmpty() || id[0] == 0.toChar()) break // padding
                val size = beInt(tag, p + 4)
                if (size <= 0 || p + 10 + size > tag.size) break
                val content = tag.copyOfRange(p + 10, p + 10 + size)
                if (id.startsWith("T")) texts[id] = decodeId3Text(content)
                if (id == "APIC") hasApic = true
                p += 10 + size
            }
            if (meta.title.isNotBlank() && texts["TIT2"] != meta.title) return "título não conferiu"
            if (meta.artist.isNotBlank() && texts["TPE1"] != meta.artist) return "artista não conferiu"
            if (meta.album.isNotBlank() && texts["TALB"] != meta.album) return "álbum não conferiu"
            if (meta.year.isNotBlank() && texts["TYER"] != meta.year) return "ano não conferiu"
            if (meta.trackNumber > 0 && texts["TRCK"] != meta.trackNumber.toString()) return "nº da faixa não conferiu"
            if (expectImg && !hasApic) return "capa não encontrada"
        }
        return null
    }

    // ─────────────────────────────────────────────────────────────────────
    // FLAC — VORBIS_COMMENT + PICTURE
    // ─────────────────────────────────────────────────────────────────────

    private fun imageDims(data: ByteArray): Pair<Int, Int> = runCatching {
        if (data.size >= 8 && data[0] == 0x89.toByte() && data[1] == 0x50.toByte()) {
            val w = beInt(data, 16)
            val h = beInt(data, 20)
            return@runCatching w to h
        }
        // JPEG: varre marcadores até o SOF0/SOF2
        var i = 2
        while (i + 9 < data.size) {
            if (data[i] != 0xFF.toByte()) { i++; continue }
            val marker = data[i + 1].toInt() and 0xFF
            if (marker == 0xC0 || marker == 0xC2) {
                val h = ((data[i + 5].toInt() and 0xFF) shl 8) or (data[i + 6].toInt() and 0xFF)
                val w = ((data[i + 7].toInt() and 0xFF) shl 8) or (data[i + 8].toInt() and 0xFF)
                return@runCatching w to h
            }
            if (marker in 0xD0..0xD9 || marker == 0x01) { i += 2; continue }
            val len = ((data[i + 2].toInt() and 0xFF) shl 8) or (data[i + 3].toInt() and 0xFF)
            i += 2 + len
        }
        0 to 0
    }.getOrDefault(0 to 0)

    private fun vorbisComment(meta: TagMeta): ByteArray {
        val out = ByteArrayOutputStream()
        val vendor = "VinyUi".toByteArray(Charsets.UTF_8)
        out.write(le32(vendor.size)); out.write(vendor)
        val fields = ArrayList<ByteArray>()
        fun add(k: String, v: String) { if (v.isNotBlank()) fields.add("$k=$v".toByteArray(Charsets.UTF_8)) }
        add("TITLE", meta.title); add("ARTIST", meta.artist); add("ALBUM", meta.album)
        add("DATE", meta.year)
        add("TRACKNUMBER", (meta.trackNumber.takeIf { it > 0 }?.toString()).orEmpty())
        add("DISCNUMBER", (meta.discNumber.takeIf { it > 0 }?.toString()).orEmpty())
        add("GENRE", meta.genre)
        add("ALBUMARTIST", meta.albumArtist)
        add("ISRC", meta.isrc)
        out.write(le32(fields.size))
        for (f in fields) { out.write(le32(f.size)); out.write(f) }
        return out.toByteArray()
    }

    private fun pictureBlock(img: Img): ByteArray {
        val (w, h) = imageDims(img.data)
        val out = ByteArrayOutputStream()
        out.write(be32(3))
        val m = img.mime.toByteArray(ISO)
        out.write(be32(m.size)); out.write(m)
        out.write(be32(0))
        out.write(be32(w)); out.write(be32(h))
        out.write(be32(24)); out.write(be32(0))
        out.write(be32(img.data.size)); out.write(img.data)
        return out.toByteArray()
    }

    private fun writeFlac(src: File, out: OutputStream, meta: TagMeta, img: Img?) {
        RandomAccessFile(src, "r").use { raf ->
            val marker = ByteArray(4)
            raf.readFully(marker)
            if (String(marker, ISO) != "fLaC") error("marcador fLaC ausente")
            var streamInfo: ByteArray? = null
            val others = ArrayList<Pair<Int, ByteArray>>()
            var audioStart = -1L
            while (true) {
                val h = ByteArray(4)
                if (raf.read(h) < 4) break
                val type = h[0].toInt() and 0x7F
                val last = (h[0].toInt() and 0x80) != 0
                val len = ((h[1].toInt() and 0xFF) shl 16) or ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
                if (len < 0) break
                val data = ByteArray(len)
                raf.readFully(data)
                when (type) {
                    0 -> streamInfo = data
                    4, 6 -> {} // reconstruídas abaixo
                    else -> others.add(type to data)
                }
                if (last) { audioStart = raf.filePointer; break }
            }
            if (audioStart < 0) error("FLAC sem bloco final")

            val blocks = ArrayList<Pair<Int, ByteArray>>()
            streamInfo?.let { blocks.add(0 to it) }
            blocks.add(4 to vorbisComment(meta))
            if (img != null) blocks.add(6 to pictureBlock(img))
            blocks.addAll(others)

            out.write("fLaC".toByteArray(ISO))
            for (i in blocks.indices) {
                val (t, d) = blocks[i]
                val len = d.size
                val lastFlag = if (i == blocks.size - 1) 0x80 else 0
                out.write(byteArrayOf((lastFlag or t).toByte(), ((len ushr 16) and 0xFF).toByte(), ((len ushr 8) and 0xFF).toByte(), (len and 0xFF).toByte()))
                out.write(d)
            }
            copyFrom(raf, audioStart, out, raf.length() - audioStart)
        }
    }

    private fun parseVorbis(d: ByteArray): Map<String, String> {
        val map = HashMap<String, String>()
        var p = 0
        fun rdLe(): Int { val v = leInt(d, p); p += 4; return v }
        val vendorLen = rdLe()
        p += vendorLen
        val count = rdLe()
        repeat(count) {
            val l = rdLe()
            if (l <= 0 || p + l > d.size) return@repeat
            val s = String(d, p, l, Charsets.UTF_8)
            p += l
            val eq = s.indexOf('=')
            if (eq > 0) map[s.substring(0, eq).uppercase()] = s.substring(eq + 1)
        }
        return map
    }

    private fun verifyFlac(file: File, meta: TagMeta, expectImg: Boolean): String? {
        RandomAccessFile(file, "r").use { raf ->
            val marker = ByteArray(4)
            raf.readFully(marker)
            if (String(marker, ISO) != "fLaC") return "arquivo não é FLAC"
            var fields: Map<String, String> = emptyMap()
            var hasImg = false
            while (true) {
                val h = ByteArray(4)
                if (raf.read(h) < 4) break
                val type = h[0].toInt() and 0x7F
                val last = (h[0].toInt() and 0x80) != 0
                val len = ((h[1].toInt() and 0xFF) shl 16) or ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
                val data = ByteArray(len)
                raf.readFully(data)
                if (type == 4) fields = parseVorbis(data)
                if (type == 6) hasImg = true
                if (last) break
            }
            if (meta.title.isNotBlank() && fields["TITLE"] != meta.title) return "título não conferiu"
            if (meta.artist.isNotBlank() && fields["ARTIST"] != meta.artist) return "artista não conferiu"
            if (meta.album.isNotBlank() && fields["ALBUM"] != meta.album) return "álbum não conferiu"
            if (meta.year.isNotBlank() && fields["DATE"] != meta.year) return "ano não conferiu"
            if (meta.trackNumber > 0 && fields["TRACKNUMBER"] != meta.trackNumber.toString()) return "nº da faixa não conferiu"
            if (expectImg && !hasImg) return "capa não encontrada"
        }
        return null
    }

    // ─────────────────────────────────────────────────────────────────────
    // M4A — moov/udta/meta/ilst
    // ─────────────────────────────────────────────────────────────────────

    private class Atom(val type: String, val start: Int, val headerLen: Int, val length: Int) {
        val payloadStart: Int get() = start + headerLen
        val end: Int get() = start + length
    }

    private fun parseAtoms(b: ByteArray, from: Int, to: Int): List<Atom> {
        val out = ArrayList<Atom>()
        var p = from
        while (p + 8 <= to) {
            val raw = beInt(b, p)
            var length = raw.toLong() and 0xFFFFFFFFL
            var headerLen = 8
            if (raw == 1 && p + 16 <= to) {
                length = beLong(b, p + 8)
                headerLen = 16
            } else if (raw == 0) {
                length = (to - p).toLong()
            }
            if (length < headerLen || p + length > to) break
            out.add(Atom(String(b, p + 4, 4, ISO), p, headerLen, length.toInt()))
            p += length.toInt()
        }
        return out
    }

    private fun rawSlice(b: ByteArray, a: Atom): ByteArray = b.copyOfRange(a.start, a.end)

    private fun atom(type: String, payload: ByteArray): ByteArray =
        be32(8 + payload.size) + type.toByteArray(ISO) + payload

    private fun dataAtomText(text: String): ByteArray =
        atom("data", byteArrayOf(1, 0, 0, 0) + text.toByteArray(Charsets.UTF_8))

    private fun dataAtomBinary(typeSet: Int, data: ByteArray): ByteArray =
        atom("data", byteArrayOf(typeSet.toByte(), 0, 0, 0) + data)

    private fun ilstItem(type: String, dataAtom: ByteArray): ByteArray = atom(type, dataAtom)

    private fun buildIlst(b: ByteArray, ilst: Atom?, meta: TagMeta, img: Img?): ByteArray {
        val out = ByteArrayOutputStream()
        val preserved: List<ByteArray> = if (ilst != null) {
            parseAtoms(b, ilst.payloadStart, ilst.end)
                .filter { it.type !in setOf(
                    "©nam", "©ART", "©alb", "©day", "©gen", "aART", "trkn", "covr",
                ) }
                .map { rawSlice(b, it) }
        } else emptyList()
        if (meta.title.isNotBlank()) out.write(ilstItem("©nam", dataAtomText(meta.title)))
        if (meta.artist.isNotBlank()) out.write(ilstItem("©ART", dataAtomText(meta.artist)))
        if (meta.album.isNotBlank()) out.write(ilstItem("©alb", dataAtomText(meta.album)))
        if (meta.year.isNotBlank()) out.write(ilstItem("©day", dataAtomText(meta.year)))
        if (meta.genre.isNotBlank()) out.write(ilstItem("©gen", dataAtomText(meta.genre)))
        if (meta.albumArtist.isNotBlank()) out.write(ilstItem("aART", dataAtomText(meta.albumArtist)))
        if (meta.trackNumber > 0 || meta.discNumber > 0) {
            val trkn = byteArrayOf(0, 0) +
                byteArrayOf(((meta.trackNumber shr 8) and 0xFF).toByte(), (meta.trackNumber and 0xFF).toByte()) +
                byteArrayOf(0, 0) +
                byteArrayOf(((meta.discNumber shr 8) and 0xFF).toByte(), (meta.discNumber and 0xFF).toByte())
            out.write(ilstItem("trkn", dataAtomBinary(0, trkn)))
        }
        if (img != null) {
            val typeSet = if (img.mime.endsWith("png")) 14 else 13
            out.write(ilstItem("covr", dataAtomBinary(typeSet, img.data)))
        }
        preserved.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun buildMeta(b: ByteArray, metaAtom: Atom?, meta: TagMeta, img: Img?): ByteArray {
        val out = ByteArrayOutputStream()
        if (metaAtom != null) {
            val kids = parseAtoms(b, metaAtom.payloadStart + 4, metaAtom.end)
            var ilstWritten = false
            for (k in kids) {
                if (k.type == "ilst") {
                    out.write(atom("ilst", buildIlst(b, k, meta, img)))
                    ilstWritten = true
                } else {
                    out.write(rawSlice(b, k))
                }
            }
            if (!ilstWritten) out.write(atom("ilst", buildIlst(b, null, meta, img)))
        } else {
            out.write(atom("ilst", buildIlst(b, null, meta, img)))
        }
        return atom("meta", ByteArray(4) + out.toByteArray())
    }

    private fun buildUdta(b: ByteArray, udta: Atom?, meta: TagMeta, img: Img?): ByteArray {
        val out = ByteArrayOutputStream()
        if (udta != null) {
            var metaWritten = false
            for (k in parseAtoms(b, udta.payloadStart, udta.end)) {
                if (k.type == "meta") {
                    out.write(buildMeta(b, k, meta, img))
                    metaWritten = true
                } else {
                    out.write(rawSlice(b, k))
                }
            }
            if (!metaWritten) out.write(buildMeta(b, null, meta, img))
        } else {
            out.write(buildMeta(b, null, meta, img))
        }
        return atom("udta", out.toByteArray())
    }

    private fun findChild(b: ByteArray, parent: Atom, type: String): Atom? =
        parseAtoms(b, parent.payloadStart, parent.end).firstOrNull { it.type == type }

    private fun fixChunkOffsets(moov: ByteArray, payloadOffset: Int, oldMoovEnd: Int, delta: Int): ByteArray {
        val out = moov.copyOf()
        for (trak in parseAtoms(out, payloadOffset, out.size).filter { it.type == "trak" }) {
            val mdia = findChild(out, trak, "mdia") ?: continue
            val minf = findChild(out, mdia, "minf") ?: continue
            val stbl = findChild(out, minf, "stbl") ?: continue
            for (child in parseAtoms(out, stbl.payloadStart, stbl.end)) {
                when (child.type) {
                    "stco" -> {
                        val count = beInt(out, child.payloadStart)
                        for (i in 0 until count) {
                            val off = child.payloadStart + 4 + i * 4
                            val v = beInt(out, off)
                            if (v > oldMoovEnd) writeBe32(out, off, v + delta)
                        }
                    }
                    "co64" -> {
                        val count = beInt(out, child.payloadStart)
                        for (i in 0 until count) {
                            val off = child.payloadStart + 4 + i * 8
                            val v = beLong(out, off)
                            if (v > oldMoovEnd) writeBe64(out, off, v + delta)
                        }
                    }
                }
            }
        }
        return out
    }

    private fun writeM4a(src: File, out: OutputStream, meta: TagMeta, img: Img?) {
        val b = src.readBytes()
        val top = parseAtoms(b, 0, b.size)
        val moov = top.firstOrNull { it.type == "moov" } ?: error("moov ausente no arquivo")
        val udta = findChild(b, moov, "udta")
        val rebuilt = ByteArrayOutputStream()
        for (c in parseAtoms(b, moov.payloadStart, moov.end)) {
            if (udta != null && c === udta) {
                rebuilt.write(buildUdta(b, c, meta, img))
            } else {
                rebuilt.write(rawSlice(b, c))
            }
        }
        var payload = rebuilt.toByteArray()
        val oldLen = moov.length
        val delta = payload.size - (oldLen - moov.headerLen)
        if (delta != 0) payload = fixChunkOffsets(payload, moov.headerLen, moov.end, delta)

        for (a in top) {
            if (a === moov) {
                out.write(be32(8 + payload.size))
                out.write("moov".toByteArray(ISO))
                out.write(payload)
            } else {
                // mdat e cia. são copiados em stream (não carrega o áudio na RAM)
                RandomAccessFile(src, "r").use { raf ->
                    copyFrom(raf, a.start.toLong(), out, a.length.toLong())
                }
            }
        }
    }

    private fun readAtomPayload(file: File, type: String): ByteArray? {
        RandomAccessFile(file, "r").use { raf ->
            var p = 0L
            val len = raf.length()
            while (p + 8 <= len) {
                raf.seek(p)
                val hdr = ByteArray(16)
                raf.readFully(hdr)
                val raw = beInt(hdr, 0)
                var length = raw.toLong() and 0xFFFFFFFFL
                var headerLen = 8
                if (raw == 1) { length = beLong(hdr, 8); headerLen = 16 }
                else if (raw == 0) length = len - p
                if (length < headerLen || p + length > len) return null
                if (String(hdr, 4, 4, ISO) == type) {
                    val payload = ByteArray((length - headerLen).toInt())
                    raf.seek(p + headerLen)
                    raf.readFully(payload)
                    return payload
                }
                p += length
            }
        }
        return null
    }

    /** Texto de um item ilst (©nam etc.): payload é um atom `data`. */
    private fun ilstText(item: ByteArray): String {
        if (item.size < 12) return ""
        return String(item, 12, item.size - 12, Charsets.UTF_8)
    }

    private fun verifyM4a(file: File, meta: TagMeta, expectImg: Boolean): String? {
        val moov = readAtomPayload(file, "moov") ?: return "moov não encontrado"
        val udta = parseAtoms(moov, 0, moov.size).firstOrNull { it.type == "udta" }
            ?: return "udta não encontrado"
        val metaA = parseAtoms(moov, udta.payloadStart, udta.end).firstOrNull { it.type == "meta" }
            ?: return "meta não encontrado"
        val ilst = parseAtoms(moov, metaA.payloadStart + 4, metaA.end).firstOrNull { it.type == "ilst" }
            ?: return "ilst não encontrado"
        var nam: String? = null
        var art: String? = null
        var alb: String? = null
        var day: String? = null
        var hasTrkn = false
        var hasImg = false
        for (item in parseAtoms(moov, ilst.payloadStart, ilst.end)) {
            val payload = moov.copyOfRange(item.payloadStart, item.end)
            when (item.type) {
                "©nam" -> nam = ilstText(payload)
                "©ART" -> art = ilstText(payload)
                "©alb" -> alb = ilstText(payload)
                "©day" -> day = ilstText(payload)
                "trkn" -> hasTrkn = true
                "covr" -> hasImg = true
            }
        }
        if (meta.title.isNotBlank() && nam != meta.title) return "título não conferiu (esperado='${
            meta.title.take(40)
        }', lido='${nam?.take(40)}')"
        if (meta.artist.isNotBlank() && art != meta.artist) return "artista não conferiu"
        if (meta.album.isNotBlank() && alb != meta.album) return "álbum não conferiu"
        if (meta.year.isNotBlank() && day != meta.year) return "ano não conferiu"
        if (meta.trackNumber > 0 && !hasTrkn) return "nº da faixa não conferiu"
        if (expectImg && !hasImg) return "capa não encontrada"
        return null
    }

    // ─────────────────────────────────────────────────────────────────────
    // OGG (Opus / Vorbis) — comentário no mesmo formato Vorbis-comment
    // ─────────────────────────────────────────────────────────────────────

    private class OggPage(
        val headerType: Int, val granule: Long, val serial: Int, val seq: Int,
        val segTable: ByteArray, val data: ByteArray,
    )

    private fun parseOggPages(b: ByteArray): List<OggPage>? = runCatching {
        val pages = ArrayList<OggPage>()
        var p = 0
        while (p + 27 <= b.size) {
            if (String(b, p, 4, ISO) != "OggS") return null
            val headerType = b[p + 5].toInt() and 0xFF
            val granule = beLong(b, p + 6)
            val serial = leInt(b, p + 14)
            val seq = leInt(b, p + 18)
            val nSeg = b[p + 26].toInt() and 0xFF
            val segStart = p + 27
            if (segStart + nSeg > b.size) return null
            var dataLen = 0
            for (i in 0 until nSeg) dataLen += (b[segStart + i].toInt() and 0xFF)
            val dataStart = segStart + nSeg
            if (dataStart + dataLen > b.size) return null
            pages.add(
                OggPage(headerType, granule, serial, seq,
                    b.copyOfRange(segStart, segStart + nSeg),
                    b.copyOfRange(dataStart, dataStart + dataLen)),
            )
            p = dataStart + dataLen
        }
        pages.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** Pacotes Ogg e, para cada um, o granule da página em que se completou. */
    private fun oggPackets(b: ByteArray): Pair<List<ByteArray>, List<Long>>? {
        val pages = parseOggPages(b) ?: return null
        val packets = ArrayList<ByteArray>()
        val granules = ArrayList<Long>()
        var cur = java.io.ByteArrayOutputStream()
        var open = false
        for (page in pages) {
            var off = 0
            for (seg in page.segTable) {
                val l = seg.toInt() and 0xFF
                cur.write(page.data, off, l)
                off += l
                if (l < 255) {
                    packets.add(cur.toByteArray())
                    granules.add(page.granule)
                    cur.reset()
                    open = false
                } else open = true
            }
        }
        if (open && cur.size() > 0) {
            packets.add(cur.toByteArray())
            granules.add(pages.last().granule)
        }
        return if (packets.size >= 2) packets to granules else null
    }

    private val OGG_CRC_LUT: IntArray = IntArray(256).also { lut ->
        for (i in 0 until 256) {
            var r = i shl 24
            for (k in 0 until 8) {
                r = if ((r and 0x80000000.toInt()) != 0) (r shl 1) xor 0x04c11db7 else (r shl 1)
            }
            lut[i] = r
        }
    }

    private fun oggCrc(b: ByteArray): Int {
        var crc = 0
        for (byte in b) {
            crc = (crc shl 8) xor OGG_CRC_LUT[((crc ushr 24) and 0xFF) xor (byte.toInt() and 0xFF)]
        }
        return crc
    }

    private fun writeLe32(b: ByteArray, o: Int, v: Int) {
        b[o] = v.toByte(); b[o + 1] = (v ushr 8).toByte()
        b[o + 2] = (v ushr 16).toByte(); b[o + 3] = (v ushr 24).toByte()
    }

    private fun writeLe64(b: ByteArray, o: Int, v: Long) {
        for (i in 0 until 8) b[o + i] = ((v ushr (8 * i)) and 0xFF).toByte()
    }

    private fun buildOggPage(
        headerType: Int, granule: Long, serial: Int, seq: Int,
        segs: List<Int>, data: ByteArray,
    ): ByteArray {
        val page = ByteArray(27 + segs.size + data.size)
        "OggS".toByteArray(ISO).copyInto(page, 0)
        page[4] = 0
        page[5] = headerType.toByte()
        writeLe64(page, 6, granule)
        writeLe32(page, 14, serial)
        writeLe32(page, 18, seq)
        writeLe32(page, 22, 0)
        page[26] = segs.size.toByte()
        for (i in segs.indices) page[27 + i] = segs[i].toByte()
        data.copyInto(page, 27 + segs.size)
        writeLe32(page, 22, oggCrc(page))
        return page
    }

    /** Re-lacing completo: pacotes → páginas Ogg válidas. */
    private fun laceOgg(
        packets: List<ByteArray>, granules: List<Long>, serial: Int, out: OutputStream,
    ) {
        var seq = 0
        var idx = 0
        var off = 0
        var continued = false
        var first = true
        var lastGranule = 0L
        val n = packets.size
        while (idx < n) {
            val segments = ArrayList<Int>()
            val data = java.io.ByteArrayOutputStream()
            var headerType = 0
            if (continued) headerType = headerType or 0x01
            if (first) { headerType = headerType or 0x02; first = false }
            // Página que não completa nenhum pacote (ex.: pacote gigante
            // atravessando páginas) mantém a posição anterior — zerar o
            // granule quebraria a busca/posição no arquivo.
            var granule = lastGranule
            while (idx < n && segments.size < 255) {
                val p = packets[idx]
                val remaining = p.size - off
                val space = 255 - segments.size
                val need = (remaining + 255) / 255 // segmentos para fechar o pacote
                if (need <= space) {
                    var o = off
                    while (o < p.size) {
                        val c = minOf(255, p.size - o)
                        segments.add(c)
                        data.write(p, o, c)
                        o += c
                    }
                    if (segments.isEmpty() || segments.last() == 255) segments.add(0)
                    granule = granules[idx]
                    lastGranule = granule
                    idx++
                    off = 0
                } else {
                    repeat(space) { segments.add(255) }
                    data.write(p, off, space * 255)
                    off += space * 255
                    break
                }
            }
            if (idx >= n && off == 0) headerType = headerType or 0x04 // EOS
            out.write(buildOggPage(headerType, granule, serial, seq++, segments, data.toByteArray()))
            continued = off > 0
        }
    }

    /** Pacote de comentário: OpusTags (sem framing bit) ou "vorbis" (com). */
    private fun commentPacket(magic: String, hasFramingBit: Boolean, meta: TagMeta, img: Img?): ByteArray {
        val body = ByteArrayOutputStream()
        val vendor = "VinyUi".toByteArray(Charsets.UTF_8)
        body.write(le32(vendor.size)); body.write(vendor)
        val fields = ArrayList<ByteArray>()
        fun add(k: String, v: String) { if (v.isNotBlank()) fields.add("$k=$v".toByteArray(Charsets.UTF_8)) }
        add("TITLE", meta.title); add("ARTIST", meta.artist); add("ALBUM", meta.album)
        add("DATE", meta.year)
        add("TRACKNUMBER", (meta.trackNumber.takeIf { it > 0 }?.toString()).orEmpty())
        add("DISCNUMBER", (meta.discNumber.takeIf { it > 0 }?.toString()).orEmpty())
        add("GENRE", meta.genre); add("ALBUMARTIST", meta.albumArtist); add("ISRC", meta.isrc)
        if (img != null) {
            val b64 = android.util.Base64.encodeToString(pictureBlock(img), android.util.Base64.NO_WRAP)
            fields.add("METADATA_BLOCK_PICTURE=$b64".toByteArray(Charsets.UTF_8))
        }
        body.write(le32(fields.size))
        for (f in fields) { body.write(le32(f.size)); body.write(f) }
        if (hasFramingBit) body.write(1)
        val head = if (hasFramingBit) byteArrayOf(3) + "vorbis".toByteArray(ISO) else "OpusTags".toByteArray(ISO)
        return head + body.toByteArray()
    }

    private fun writeOgg(src: File, out: OutputStream, meta: TagMeta, img: Img?) {
        val b = src.readBytes()
        val (packets, granules) = oggPackets(b)
            ?: error("Ogg inválido (não achei os pacotes de cabeçalho)")
        val serial = parseOggPages(b)?.firstOrNull()?.serial ?: 0
        // Pacote 0 = identificação (OpusHead/"\x01vorbis"); pacote 1 = comentário.
        val second = packets.getOrNull(1) ?: error("Ogg sem pacote de comentário")
        val vorbis = second.size >= 7 && String(second, 1, 6, ISO) == "vorbis"
        val comments = commentPacket(if (vorbis) "vorbis" else "OpusTags", vorbis, meta, img)
        val newPackets = ArrayList<ByteArray>()
        val newGranules = ArrayList<Long>()
        newPackets.add(packets[0]); newGranules.add(0L)
        newPackets.add(comments); newGranules.add(0L)
        for (i in 2 until packets.size) { newPackets.add(packets[i]); newGranules.add(granules[i]) }
        laceOgg(newPackets, newGranules, serial, out)
    }

    private fun parseVorbisCommentBody(d: ByteArray): Map<String, String> {
        val map = HashMap<String, String>()
        if (d.size < 8) return map
        var p = 0
        fun rdLe(): Int { val v = leInt(d, p); p += 4; return v }
        val vendorLen = rdLe()
        p += vendorLen
        val count = rdLe()
        repeat(count) {
            val l = rdLe()
            if (l <= 0 || p + l > d.size) return@repeat
            val s = String(d, p, l, Charsets.UTF_8)
            p += l
            val eq = s.indexOf('=')
            if (eq > 0) map[s.substring(0, eq).uppercase()] = s.substring(eq + 1)
        }
        return map
    }

    private fun verifyOgg(file: File, meta: TagMeta, expectImg: Boolean): String? {
        val b = file.readBytes()
        val (packets, _) = oggPackets(b) ?: return "Ogg inválido"
        val second = packets.getOrNull(1) ?: return "sem pacote de comentário"
        val vorbis = second.size >= 7 && String(second, 1, 6, ISO) == "vorbis"
        val bodyStart = if (vorbis) 7 else 8
        if (second.size < bodyStart) return "comentário vazio"
        val fields = parseVorbisCommentBody(second.copyOfRange(bodyStart, second.size))
        if (meta.title.isNotBlank() && fields["TITLE"] != meta.title) return "título não conferiu"
        if (meta.artist.isNotBlank() && fields["ARTIST"] != meta.artist) return "artista não conferiu"
        if (meta.album.isNotBlank() && fields["ALBUM"] != meta.album) return "álbum não conferiu"
        if (meta.year.isNotBlank() && fields["DATE"] != meta.year) return "ano não conferiu"
        if (meta.trackNumber > 0 && fields["TRACKNUMBER"] != meta.trackNumber.toString()) return "nº da faixa não conferiu"
        if (expectImg && fields["METADATA_BLOCK_PICTURE"].isNullOrBlank()) return "capa não encontrada"
        return null
    }

// ─────────────────────────────────────────────────────────────────────
    // utilitário
    // ─────────────────────────────────────────────────────────────────────

    private fun copyFrom(raf: RandomAccessFile, from: Long, out: OutputStream, count: Long) {
        raf.seek(from)
        val buf = ByteArray(1 shl 16)
        var remaining = count
        while (remaining > 0) {
            val n = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
    }
}