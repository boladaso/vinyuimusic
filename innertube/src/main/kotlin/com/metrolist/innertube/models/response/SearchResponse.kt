package com.metrolist.innertube.models.response

import com.metrolist.innertube.models.Continuation
import com.metrolist.innertube.models.MusicResponsiveListItemRenderer
import com.metrolist.innertube.models.Tabs
import kotlinx.serialization.Serializable

@Serializable
data class SearchResponse(
    val contents: Contents?,
    val continuationContents: ContinuationContents?,
) {
    @Serializable
    data class Contents(
        val tabbedSearchResultsRenderer: Tabs?,
    )

    @Serializable
    data class ContinuationContents(
        val musicShelfContinuation: MusicShelfContinuation? = null,
    ) {
        @Serializable
        data class MusicShelfContinuation(
            val contents: List<Content> = emptyList(),
            val continuations: List<Continuation>? = null,
        ) {
            @Serializable
            data class Content(
                // Nullable like the equivalent first-page MusicShelfRenderer.Content:
                // a continuation shelf may end with non-song items
                // (continuationItemRenderer, promos, "did you mean" rows) that must
                // not fail the whole page decode.
                val musicResponsiveListItemRenderer: MusicResponsiveListItemRenderer? = null,
            )
        }
    }
}
