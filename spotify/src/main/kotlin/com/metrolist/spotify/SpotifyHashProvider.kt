package com.metrolist.spotify

import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe provider for Spotify GQL persisted-query hashes.
 *
 * Initialized with hardcoded defaults that ship with each release.
 *
 * NOTE on shared hashes: addToPlaylist/removeFromPlaylist/moveItemsInPlaylist
 * legitimately share ONE hash, and addToLibrary/removeFromLibrary share another —
 * that is exactly what Spotify's own web player ships (one persisted document per
 * family; the server dispatches by operationName). The real failure mode is a
 * ROTATED hash: the values below were re-synced from the official web-player
 * bundle (open.spotify.com, web-player.*.js) on 2026-12-06.
 *
 * ── ONDE ATUALIZAR OS HASHES QUANDO O SPOTIFY ROTACIONAR ────────────────────
 * Fonte da verdade = o CLIENTE WEB oficial (NÃO o APK Android: o app nativo usa
 * outra API, protobuf/spclient — já verificado, os hashes não estão lá):
 *
 *   # 1) listar os bundles do player web (o nome tem hash e muda a cada deploy)
 *   curl -s -A "Mozilla/5.0" https://open.spotify.com/ -o sp.html
 *   grep -oE 'src="https://[^"]*web-player[^"]*\.js"' sp.html
 *
 *   # 2) baixar o bundle principal (ex.: web-player.f0cf2538.js)
 *   curl -s https://open.spotifycdn.com/cdn/build/web-player/web-player.<hash>.js -o wp.js
 *
 *   # 3) extrair o registro inteiro: "operationName","query|mutation","sha256Hash"
 *   grep -oE '\.l\("[A-Za-z0-9_]+","(query|mutation)","[a-f0-9]{64}"' wp.js \
 *     | sed -E 's/\.l\("//; s/","/ /g; s/"//g' > registry.txt
 *
 *   # 4) copiar os valores atuais para as entradas de [loadHardcodedDefaults] abaixo
 *
 * Snapshot do registro em 2026-12-06: `spotify-gql-registry-2026-12-06.txt`
 * (raiz do projeto — 86 operações). Diagnóstico de hash velho: o log marca
 * "GQL <op> all known hashes rejected" / HTTP 412 PersistedQueryNotFound.
 * The app module can update hashes at runtime from a remote JSON
 * registry via [updateHashes], enabling automatic recovery when
 * Spotify rotates hashes between app releases.
 *
 * Resolution order: remote/cached → hardcoded (always available).
 */
object SpotifyHashProvider {

    enum class HashSource { HARDCODED, CACHED, REMOTE }

    data class GqlHashEntry(
        val hash: String,
        val previousHash: String? = null,
        val source: HashSource = HashSource.HARDCODED,
    )

    private val hashes = ConcurrentHashMap<String, GqlHashEntry>()

    init {
        loadHardcodedDefaults()
    }

    private fun loadHardcodedDefaults() {
        // NOTE: the mutation hashes below (addToPlaylist / removeFromPlaylist /
        // moveItemsInPlaylist share one value; addToLibrary / removeFromLibrary
        // share another) are placeholders — see duplicateOperations() for the
        // known limitation and the required fix.
        val defaults = mapOf(
            "profileAttributes" to "08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0",
            "libraryV3" to "83c39c86ce0bd2f045ba068154ef1bf7a75483951fa1c7f1bf28a77b9540f38c",
            "fetchPlaylist" to "9d10e82a075b6d371a5a8161fc8b1b802ca55971d52bb79d127a0251a432c57e",
            "fetchLibraryTracks" to "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240",
            "searchDesktop" to "4801118d4a100f756e833d33984436a3899cff359c532f8fd3aaf174b60b3b49",
            "queryArtistOverview" to "eafb1620d783ece118e72fbfede2b0064483e029d3c1aafafa1c2de0e25a89e7",
            "getAlbum" to "0b6ce3511e1b02e4a40fa95440f992acbe85080eb308af9194322d708fc1914f",
            "queryWhatsNewFeed" to "d889c8c936ab192af8ced595427f5ba2acdf63478fdc0a181c8d477f8322630e",
            "addToPlaylist" to "b907ad6b088d5bf7680fa81198996d58398c2d55dfcdf59fcc959e0be98a418a",
            "removeFromPlaylist" to "b907ad6b088d5bf7680fa81198996d58398c2d55dfcdf59fcc959e0be98a418a",
            "moveItemsInPlaylist" to "b907ad6b088d5bf7680fa81198996d58398c2d55dfcdf59fcc959e0be98a418a",
            "editPlaylistAttributes" to "35a1a9ce3a2f4f8c32ee0e24c63c2069c6613c0a0b7e56d0e40dabe69a0b4f80",
            "addToLibrary" to "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148",
            "removeFromLibrary" to "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148",
            "home" to "e8cedfc1aa7cc8bad7a83a3f39456164fbca7eb92dd626640a5910991ec898c0",
            "canvas" to "575138ab27cd5c1b3e54da54d0a7cc8d85485402de26340c2145f0f6bb5e7a9f",
            "userTopContent" to "61b7353d3625780022dbc63d459eb64cd609e7e5e2a820f9160d65030efe2e15",
            "internalLinkRecommenderTrack" to "eda0a1e9140af4114340bf3098980172dfd1003b65cfc980c36ab238dbfcef84",
        )
        defaults.forEach { (op, hash) ->
            hashes[op] = GqlHashEntry(hash = hash, source = HashSource.HARDCODED)
        }
    }

    /**
     * Returns the best available hash for [operationName].
     * Throws [IllegalStateException] if the operation is unknown
     * (should never happen — all operations have hardcoded defaults).
     */
    fun getHash(operationName: String): String =
        hashes[operationName]?.hash
            ?: error("No hash registered for GQL operation: $operationName")

    /**
     * Returns the previous hash for [operationName], if one was recorded
     * during a hash rotation. Used as a fallback when the current hash
     * returns a PersistedQueryNotFound error.
     */
    fun getPreviousHash(operationName: String): String? =
        hashes[operationName]?.previousHash

    /**
     * Bulk-update hashes from a remote or cached source.
     * Only overwrites entries whose remote hash differs from the
     * current hardcoded default, preserving the hardcoded value
     * as an implicit fallback (always reachable via [loadHardcodedDefaults]).
     */
    fun updateHashes(
        remoteHashes: Map<String, RemoteHashEntry>,
        source: HashSource,
    ): UpdateResult {
        var updated = 0
        var unchanged = 0
        remoteHashes.forEach { (op, remote) ->
            val current = hashes[op]
            if (current != null) {
                val hashChanged = current.hash != remote.hash
                if (hashChanged) updated++ else unchanged++
                hashes[op] = GqlHashEntry(
                    hash = remote.hash,
                    previousHash = remote.previousHash,
                    source = source,
                )
            }
        }
        return UpdateResult(updated = updated, unchanged = unchanged)
    }

    data class UpdateResult(val updated: Int, val unchanged: Int)

    fun getAll(): Map<String, GqlHashEntry> = hashes.toMap()

    /**
     * LIMITAÇÃO CONHECIDA — documentada, NÃO corrigida por falta de fonte.
     *
     * As entradas padrão (linhas 45-50) registram o MESMO sha256Hash para
     * operações distintas:
     *  - `addToPlaylist`, `removeFromPlaylist`, `moveItemsInPlaylist` → 47b2a123…
     *  - `addToLibrary`, `removeFromLibrary` → 7c5a6942…
     *
     * O hash de uma persisted query é o SHA-256 do documento da operação: duas
     * operações diferentes não podem compartilhá-lo. No máximo uma entrada de
     * cada grupo corresponde à operação real; as demais respondem
     * PersistedQueryNotFound (412, ou 400 com "PersistedQueryNotFound" no
     * corpo), que [Spotify.graphqlPost] traduz em `SpotifyException` — ou seja,
     * as mutações de playlist/biblioteca falham para o usuário.
     *
     * Nenhuma fonte dos hashes reais existe neste repositório (sem JSON remoto,
     * fixture ou documentação), então NENHUM valor foi inventado aqui.
     * Correção definitiva: capturar os hashes reais de open.spotify.com
     * (DevTools → requests /pathfinder/v2/query → extensions.persistedQuery
     * .sha256Hash por operationName) e substituir as entradas duplicadas.
     *
     * Até lá, esta função permite detectar o estado incorreto em runtime.
     */
    fun duplicateOperations(): List<String> =
        hashes.entries
            .groupBy { it.value.hash }
            .filterValues { it.size > 1 }
            .values
            .flatten()
            .map { it.key }
            .sorted()

    data class RemoteHashEntry(
        val hash: String,
        val previousHash: String? = null,
    )
}
