package dev.lelonio.square.data

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Matches a track from one catalogue to the equivalent track in another.
 *
 * Platform IDs are never compared across services. A title, credited artist
 * and (when both sources supply it) a plausible duration are required so a
 * same-named song by a different artist is not silently added to a Blend.
 */
object BlendTrackMatcher {

    fun match(source: CatalogTrack, candidates: List<CatalogTrack>): CatalogTrack? {
        val sourceTitle = normalize(source.name)
        if (sourceTitle.isBlank()) return null
        val sourceArtists = artistKeys(source.artist)

        return candidates.asSequence()
            .filterNot { it.isEpisode }
            .filter { normalize(it.name) == sourceTitle }
            .mapNotNull { candidate ->
                val candidateArtists = artistKeys(candidate.artist)
                val artistScore = when {
                    sourceArtists.isEmpty() || candidateArtists.isEmpty() -> 0
                    sourceArtists.any { it in candidateArtists } ||
                        candidateArtists.any { it in sourceArtists } -> 2
                    normalize(source.artist) == normalize(candidate.artist) -> 3
                    else -> return@mapNotNull null
                }

                val durationDelta = if (source.durationMs > 0 && candidate.durationMs > 0) {
                    abs(source.durationMs - candidate.durationMs)
                } else {
                    0L
                }
                if (durationDelta > MAX_DURATION_DELTA_MS) return@mapNotNull null

                candidate to (artistScore * 100_000L - durationDelta)
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun artistKeys(value: String): Set<String> =
        value.split(Regex(",|;|&| feat\\.? | featuring | x ", RegexOption.IGNORE_CASE))
            .map(::normalize)
            .filter(String::isNotBlank)
            .toSet()

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .filter(Char::isLetterOrDigit)

    private const val MAX_DURATION_DELTA_MS = 20_000L
}


/** A resolved Blend row and the canonical catalogue URI it came from. */
data class ResolvedBlendTracks(
    val tracks: List<CatalogTrack>,
    val sourceUris: Map<String, List<String>>,
)

/**
 * Keeps the canonical Firestore URI when a row is mapped into another catalogue.
 *
 * Two different source URIs can resolve to the same target track. Keep one row
 * so the shared list does not show duplicates, but retain every source URI so
 * deleting that row removes all of its canonical Firestore entries.
 */
object BlendTrackResolutionMapper {
    fun map(sourceAndResolved: List<Pair<String, CatalogTrack>>): ResolvedBlendTracks {
        val grouped = sourceAndResolved.groupBy { it.second.uri }
        return ResolvedBlendTracks(
            tracks = grouped.values.map { it.first().second },
            sourceUris = grouped.mapValues { (_, matches) ->
                matches.map { it.first }.distinct()
            },
        )
    }
}
