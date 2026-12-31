package dev.lelonio.square.ui.library

import androidx.compose.foundation.background
import dev.lelonio.square.ui.components.glassMenuTrigger
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import dev.lelonio.square.ui.components.horizontalEdgeFade
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.lelonio.square.ui.glass.backdrop.Backdrop
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.sortedByRecentlyOpened
import dev.lelonio.square.data.withLocalFilesFirst
import dev.lelonio.square.data.withLikedSecond
import dev.lelonio.square.data.withPinnedFirst
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.glass.LiquidButton
import dev.lelonio.square.ui.glass.pressable
import dev.lelonio.square.ui.player.GlassFilm
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim
import dev.lelonio.square.ui.theme.softShadow
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitCancellation
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import dev.lelonio.square.ui.components.CHOICE_MENU_WIDTH
import dev.lelonio.square.ui.components.GlassChoiceMenu
import dev.lelonio.square.ui.glass.backdrop.backdrops.layerBackdrop
import dev.lelonio.square.ui.glass.backdrop.backdrops.rememberCombinedBackdrop
import dev.lelonio.square.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import dev.lelonio.square.ui.glass.backdrop.backdrops.rememberBackdropFreeze
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.fill.PushPin
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowsDownUp
import com.adamglin.phosphoricons.regular.ListBullets
import com.adamglin.phosphoricons.regular.ChartBar
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.SquaresFour

/** How the playlists are arranged. */
private enum class Layout { GRID, LIST }

/** What the library is sorted by. */
private enum class Order(val key: String, @StringRes val label: Int) {
    RECENT("recent", R.string.recently_opened),
    NAME("name", R.string.name),
    ADDED("added", R.string.spotify_order),
}

/**
 * Which kind of thing the library is showing.
 *
 * The chips used to be the sort, which put the three least-used controls in the
 * most prominent place on the screen and left no way at all to say "only
 * albums". The sort is a menu now; the chips answer the question a library is
 * actually asked, which is what am I looking at.
 */
private enum class Filter(@StringRes val label: Int, @StringRes val count: Int) {
    ALL(R.string.library_all, R.string.item_count),
    PLAYLISTS(R.string.playlists, R.string.playlist_count),
    ARTISTS(R.string.artists, R.string.artist_count),
    ALBUMS(R.string.albums, R.string.album_count),
    PODCASTS(R.string.podcasts, R.string.podcast_count),
}

/**
 * Every playlist on the account.
 *
 * Rewritten alongside the home page and for the same reason: this was a plain
 * Material list with a divider between every row, which is the one thing on
 * screen that cannot be made of glass. It is now the same material as the rest —
 * and, being the screen you come to when you know what you are looking for, it
 * gets the controls the home page has no room for: a grid, and a sort.
 */
@Composable
fun LibraryScreen(
    state: MainViewModel.UiState,
    contentPadding: PaddingValues,
    onLogIn: () -> Unit,
    onRetry: () -> Unit,
    /** Off the network by choice, from the wait; see ConnectingState. */
    onGoOffline: () -> Unit = {},
    onLogOut: () -> Unit,
    onOpenPlaylist: (CatalogPlaylist) -> Unit,
    /** URIs most recently opened first; see PlaylistOrderStore. */
    playlistOrder: List<String>,
    /** URIs the listener pinned to the top; see PinnedPlaylistStore. */
    pinned: List<String> = emptyList(),
    /** False when the source cannot be written to; see MusicBackend. */
    canEdit: Boolean = false,
    onCreatePlaylist: () -> Unit = {},
    /** Creates a shared Flixmode Blend from a Spotify playlist URL/URI. */
    onCreateBlend: (suspend (String) -> CatalogPlaylist)? = null,
    /** Opens a selected Firestore-backed Blend. */
    onOpenBlend: (String, String) -> Unit = { _, _ -> },
    /** Long press: rename and delete live in a sheet, like a track's actions. */
    onPlaylistMenu: (CatalogPlaylist) -> Unit = {},
    /** The artists the account follows; empty leaves the shelf out entirely. */
    artists: List<dev.lelonio.square.data.SearchItem> = emptyList(),
    onOpenArtist: (dev.lelonio.square.data.SearchItem) -> Unit = {},
    onUnfollowArtist: (dev.lelonio.square.data.SearchItem) -> Unit = {},
    onHideArtistArtwork: (String) -> Unit = {},
    /** The albums the account has saved; see MainViewModel.savedAlbums. */
    albums: List<CatalogPlaylist> = emptyList(),
    /** The podcasts the account follows; none leaves their chip out. */
    podcasts: List<CatalogPlaylist> = emptyList(),
    /** Tries the servers again from the offline banner; null hides the button. */
    onRetryOnline: (suspend () -> Boolean)? = null,
    /**
     * Suggest signing in to the source's account: the library is the page an
     * account fills, so it is the first place its absence shows.
     */
    signInHint: Boolean = false,
    onSignIn: () -> Unit = {},
    /** Signed out of Spotify: the other source, and the settings; see SignedOutOptions. */
    onUseYouTube: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    listeningEvents: List<dev.lelonio.square.data.ListeningEvent>? = null,
    /** Whether those were played from Spotify, rather than YouTube Music. */
    listeningFromSpotify: Boolean = true,
    backdrop: Backdrop,
) {
    when (state) {
        // The same page the home tab shows signed out, mark and all: the two
        // are one state reached from two tabs, and a plain title here made
        // them read as two different apps.
        MainViewModel.UiState.LoggedOut -> Centered {
            dev.lelonio.square.ui.components.AppGlyph(64.dp)
            dev.lelonio.square.ui.components.FlixmodeWordmark(height = 28.dp)
            Text(
                stringResource(R.string.unofficial_client),
                style = MaterialTheme.typography.bodyMedium,
                color = InkDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 40.dp),
            )
            GlassAction(stringResource(R.string.log_in_with_spotify), backdrop, onLogIn)
            dev.lelonio.square.ui.components.SignedOutOptions(onUseYouTube, onOpenSettings)
        }

        MainViewModel.UiState.Connecting,
        MainViewModel.UiState.Loading,
        -> dev.lelonio.square.ui.components.ConnectingState(backdrop, onGoOffline)

        is MainViewModel.UiState.Failed -> Centered {
            Text(
                state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = InkDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 40.dp),
            )
            GlassAction(stringResource(R.string.retry), backdrop, onRetry)
            GlassAction(stringResource(R.string.log_out), backdrop, onLogOut)
        }

        is MainViewModel.UiState.Ready -> {
            // Both are the listener's own decision about their library rather
            // than a mode of this screen, so they are read from where they were
            // left and written as they change; see LibraryViewStore.
            val appContext = LocalContext.current.applicationContext
            val view = remember(appContext) {
                (appContext as dev.lelonio.square.SquareApplication).libraryView
            }
            var layout by remember { mutableStateOf(if (view.grid) Layout.GRID else Layout.LIST) }
            var order by remember {
                mutableStateOf(Order.entries.firstOrNull { it.key == view.order } ?: Order.RECENT)
            }
            var filter by remember { mutableStateOf(Filter.ALL) }
            var sortOpen by remember { mutableStateOf(false) }
            var recapOpen by remember { mutableStateOf(false) }
            // Recorded so the menu has the tiles behind it to blur, rather than
            // the page colour: over a flat fill glass has nothing to bend and
            // comes out looking like a hole. Safe to record — the menu is drawn
            // outside the grid, so nothing in this layer samples it.
            val listBackdrop = rememberLayerBackdrop()
            val listBackdropFreeze = rememberBackdropFreeze()
            val gridState = rememberLazyGridState()
            val listState = rememberLazyListState()
            var descending by remember { mutableStateOf(view.descending) }
            val onOrderChosen: (Order) -> Unit = {
                order = it
                view.order = it.key
            }
            var sortAnchor by remember { mutableStateOf(androidx.compose.ui.unit.IntRect.Zero) }
            val sortTrigger = dev.lelonio.square.ui.components.rememberGlassMenuTrigger()

            val artistItems = remember(artists) {
                artists.map { artist ->
                    CatalogPlaylist(
                        uri = artist.uri,
                        name = artist.title,
                        artworkUrl = artist.artworkUrl,
                        isArtist = true,
                    )
                }
            }

            // Firestore Blend lists belong to the same playlist collection in
            // the library UI; they are not a separate shelf or special row.
            val blendRepository = remember { dev.lelonio.square.data.BlendRepository() }
            var blendEntries by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
            var blendMembers by remember { mutableStateOf(emptyMap<String, List<String>>()) }
            var blendCovers by remember { mutableStateOf(emptyMap<String, String>()) }
            LaunchedEffect(blendRepository) {
                val registration = blendRepository.observeMyBlends(
                    onChange = { blendEntries = it },
                    onError = { android.util.Log.w("LibraryScreen", "Could not load Blend lists", it) },
                )
                try { awaitCancellation() } finally { registration.remove() }
            }
            val blendIds = remember(blendEntries) { blendEntries.map { it.first } }
            DisposableEffect(blendIds) {
                val registrations = blendIds.map { blendId ->
                    blendRepository.observeBlend(
                        blendId = blendId,
                        onChange = { document ->
                            if (document == null) {
                                // A Blend deleted by the other member must disappear
                                // from this library shelf as well as the Blend panel.
                                blendEntries = blendEntries.filterNot { it.first == blendId }
                                blendMembers = blendMembers - blendId
                                blendCovers = blendCovers - blendId
                            } else {
                                val names = (document["members"] as? List<*>).orEmpty()
                                    .mapNotNull { member ->
                                        (member as? Map<*, *>)?.get("displayName")?.toString()
                                            ?.takeIf { it.isNotBlank() }
                                    }.distinct()
                                blendMembers = if (names.isEmpty()) blendMembers - blendId
                                    else blendMembers + (blendId to names)
                                val cover = document["coverUrl"]?.toString()?.takeIf { it.isNotBlank() }
                                blendCovers = if (cover == null) blendCovers - blendId
                                    else blendCovers + (blendId to cover)
                            }
                        },
                        onError = { android.util.Log.w("LibraryScreen", "Could not load Blend members", it) },
                    )
                }
                onDispose { registrations.forEach { it.remove() } }
            }
            val blendPlaylists = remember(blendEntries, blendMembers, blendCovers) {
                blendEntries.map { (blendId, fallbackName) ->
                    val names = blendMembers[blendId].orEmpty()
                    CatalogPlaylist(
                        uri = dev.lelonio.square.data.BlendRepository.playlistUri(blendId),
                        name = if (names.size >= 2) names.joinToString(" ve ") + " Blend" else fallbackName,
                        artworkUrl = blendCovers[blendId],
                        subtitle = names.joinToString(" · ").ifBlank { "Ortak çalma listesi" },
                    )
                }
            }

            // What the chips are asking for, before any sorting.
            val shown = remember(state.playlists, blendPlaylists, albums, artistItems, podcasts, filter) {
                when (filter) {
                    Filter.ALL -> (state.playlists + blendPlaylists + albums + podcasts).distinctBy { it.uri }
                    Filter.PODCASTS -> podcasts.distinctBy { it.uri }
                    Filter.PLAYLISTS -> (state.playlists + blendPlaylists).distinctBy { it.uri }
                    Filter.ALBUMS -> albums.distinctBy { it.uri }
                    Filter.ARTISTS -> artistItems.distinctBy { it.uri }
                }
            }

            // What the field at the top of the list is asking for, on top of the
            // chips: the same act as the field inside a record, narrowing what
            // is already here rather than fetching anything.
            var query by remember { mutableStateOf("") }
            val matching = remember(shown, query) {
                if (query.isBlank()) shown
                else shown.filter { it.name.contains(query.trim(), ignoreCase = true) }
            }

            val playlists = remember(matching, playlistOrder, pinned, order, descending) {
                when (order) {
                    Order.RECENT -> matching.sortedByRecentlyOpened(playlistOrder)
                    Order.NAME -> matching.sortedWith(
                        compareBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                    )
                    // The order the account added them, which is what the
                    // rootlist arrives in.
                    Order.ADDED -> matching
                }
                    // The direction belongs to the sort rather than beside it:
                    // reversing "recently opened" is "least recently", and a
                    // separate control for that would be a second sort.
                    .let { if (descending) it.reversed() else it }
                    // The phone's own music and what is kept on it outrank
                    // the sort: they are not playlists competing for a place
                    // but fixed shelves of the library, and one nobody has
                    // opened yet would otherwise sit sixtieth among lists.
                    .withLocalFilesFirst()
                    // And pinning outranks even those: it is the one
                    // instruction the listener gave about this list
                    // themselves, and a shelf they never asked for standing
                    // above the lists they chose to keep at the top is the app
                    // overruling them (#25).
                    .withPinnedFirst(pinned)
                    // Once more at the end, because every row below is keyed
                    // on its address and a list that holds one twice does not
                    // draw, it crashes. Spotify can hand the same playlist back
                    // twice, and a paged list can repeat an item across pages.
                    .distinctBy { it.uri }
            }

            // The month in music takes the library's place while it is open,
            // and gives it back as it was: the scroll positions and choices
            // above are held outside this.
            AnimatedContent(
                targetState = recapOpen && listeningEvents != null,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "libraryRecap",
            ) { showRecap ->
            if (showRecap) {
                MonthlyListeningPage(
                    events = listeningEvents.orEmpty(),
                    fromSpotify = listeningFromSpotify,
                    backdrop = backdrop,
                    contentPadding = contentPadding,
                    onBack = { recapOpen = false },
                )
            } else {
            Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                // On its side the screen is short, and the heading held still
                // over the list covered half of it: there it scrolls away with
                // the list instead, as the first thing in it.
                val sideways = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
                    android.content.res.Configuration.ORIENTATION_LANDSCAPE
                // The order, a disc at the end of the filter chips, the size of
                // the header's buttons: upstream's GlassPullDownButton, which
                // the sort menu grows out of. The order chosen is ticked in it.
                val sortButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                    dev.lelonio.square.ui.components.GlassPullDownButton(
                        icon = PhosphorIcons.Regular.ArrowsDownUp,
                        semanticLabel = stringResource(R.string.sort) + ": " + stringResource(order.label),
                        onOpen = { sortOpen = true },
                        onAnchor = { sortAnchor = it },
                        backdrop = backdrop,
                        trigger = sortTrigger,
                        ink = Ink,
                        buttonSize = 42.dp,
                        modifier = buttonModifier,
                    )
                }
                val heading: @Composable () -> Unit = {
                    Header(
                        count = playlists.size,
                        layout = layout,
                        order = order,
                        filter = filter,
                        hasPodcasts = podcasts.isNotEmpty(),
                        backdrop = backdrop,
                        topPadding = contentPadding.calculateTopPadding(),
                        onLayout = {
                            layout = it
                            view.grid = it == Layout.GRID
                        },
                        onOrder = { onOrderChosen(it) },
                        onFilter = { filter = it },
                        sort = { sortButton(Modifier.padding(end = 20.dp)) },
                        canEdit = canEdit,
                        onCreatePlaylist = onCreatePlaylist,
                        onOpenRecap = if (listeningEvents != null) ({ recapOpen = true }) else null,
                    )
                }
                if (!sideways) heading()


                val listPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 8.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                )

                when (layout) {
                    Layout.GRID -> LazyVerticalGrid(
                        state = gridState,
                        // As many as fit: two on a phone held upright, five or six on its side,
                        // where two filled the screen with a pair of tiles taller than it.
                        columns = GridCells.Adaptive(minSize = 150.dp),
                        contentPadding = listPadding,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .topFade(enabled = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600) { scrolledAway(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) }
                            .nestedScroll(listBackdropFreeze.connection)
                            .layerBackdrop(
                                listBackdrop,
                                frozen = { listBackdropFreeze.frozen() || gridState.isScrollInProgress },
                            ),
                    ) {
                        if (sideways) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "heading") {
                                Box(Modifier.bleed(20.dp)) { heading() }
                            }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
                            dev.lelonio.square.ui.components.ListSearchField(
                                query = query,
                                onQuery = { query = it },
                                placeholder = stringResource(R.string.search_library),
                                backdrop = backdrop,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }

                        // Why the library is shorter than usual, at the top
                        // of the library. Nothing at all when there is a
                        // connection; see OfflineNotice.
                        item(span = { GridItemSpan(maxLineSpan) }, key = "offline") {
                            dev.lelonio.square.ui.components.OfflineNotice(onRetry = onRetryOnline)
                        }

                        if (signInHint) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "sign-in") {
                                dev.lelonio.square.ui.components.SignInHint(onSignIn = onSignIn)
                            }
                        }

                        if (filter == Filter.ALL || filter == Filter.PLAYLISTS) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "blend") { BlendEntry(onCreateBlend, onOpenPlaylist, onOpenBlend, state.displayName, state.avatarUrl, showPlaylists = false) }
                        }
                        if (artists.isNotEmpty() && filter == Filter.ALL) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "artists") {
                                ArtistShelf(artists, onOpenArtist)
                            }
                        }

                        items(playlists, key = { "pl_${it.uri}" }) { playlist ->
                            val artist = artists.firstOrNull { it.uri == playlist.uri }
                            GridTile(
                                playlist,
                                pinned = playlist.uri in pinned,
                                onClick = { open(playlist, artists, onOpenPlaylist, onOpenArtist) },
                                onLongClick = if (canEdit) {
                                    { onPlaylistMenu(playlist) }
                                } else {
                                    null
                                },
                                onUnfollow = artist?.let { { onUnfollowArtist(it) } },
                                onHideArtwork = artist?.artworkUrl?.let { url -> { onHideArtistArtwork(url) } },
                            )
                        }
                    }

                    Layout.LIST -> LazyColumn(
                        state = listState,
                        contentPadding = listPadding,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .topFade(enabled = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600) { scrolledAway(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }
                            .nestedScroll(listBackdropFreeze.connection)
                            .layerBackdrop(
                                listBackdrop,
                                frozen = { listBackdropFreeze.frozen() || listState.isScrollInProgress },
                            ),
                    ) {
                        if (sideways) {
                            item(key = "heading") { Box(Modifier.bleed(20.dp)) { heading() } }
                        }
                        if (filter == Filter.ALL || filter == Filter.PLAYLISTS) {
                            item(key = "blend") { BlendEntry(onCreateBlend, onOpenPlaylist, onOpenBlend, state.displayName, state.avatarUrl) }
                        }
                        item(key = "search") {
                            dev.lelonio.square.ui.components.ListSearchField(
                                query = query,
                                onQuery = { query = it },
                                placeholder = stringResource(R.string.search_library),
                                backdrop = backdrop,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }

                        item(key = "offline") {
                            dev.lelonio.square.ui.components.OfflineNotice(onRetry = onRetryOnline)
                        }

                        if (signInHint) {
                            item(key = "sign-in") {
                                dev.lelonio.square.ui.components.SignInHint(
                                    onSignIn = onSignIn,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                                )
                            }
                        }

                        if (artists.isNotEmpty() && filter == Filter.ALL) {
                            item(key = "artists") { ArtistShelf(artists, onOpenArtist) }
                        }

                        items(playlists, key = { "pl_${it.uri}" }) { playlist ->
                            val artist = artists.firstOrNull { it.uri == playlist.uri }
                            ListRow(
                                playlist,
                                pinned = playlist.uri in pinned,
                                onClick = { open(playlist, artists, onOpenPlaylist, onOpenArtist) },
                                onLongClick = if (canEdit) {
                                    { onPlaylistMenu(playlist) }
                                } else {
                                    null
                                },
                                onUnfollow = artist?.let { { onUnfollowArtist(it) } },
                                onHideArtwork = artist?.artworkUrl?.let { url -> { onHideArtistArtwork(url) } },
                            )
                        }
                    }
                }
            }


            // The app's own menu rather than Material's card: see GlassMenu.
            // The same one the track sort on a playlist page opens, for the
            // same reason — a menu that arrives from another design system is
            // the one surface on screen that says so.
            GlassChoiceMenu(
                visible = sortOpen,
                anchor = sortAnchor,
                backdrop = rememberCombinedBackdrop(backdrop, listBackdrop),
                onDismiss = { sortOpen = false },
                trigger = sortTrigger,
                // "Aperte di recente" and its tick do not fit in 200.
                width = 240.dp,
            ) {
                Order.entries.forEach { entry ->
                    dev.lelonio.square.ui.components.GlassMenuItem(
                        stringResource(entry.label),
                        selected = entry == order,
                        onClick = {
                            sortOpen = false
                            onOrderChosen(entry)
                        },
                    )
                }
                dev.lelonio.square.ui.components.GlassMenuDivider()

                // Deliberately leaves the menu open: the direction is the one
                // choice people flip back and forth to compare, and reopening
                // for each flip makes a sort feel heavy.
                dev.lelonio.square.ui.components.GlassMenuItem(
                    stringResource(R.string.sort_descending),
                    selected = descending,
                    onClick = {
                        descending = !descending
                        view.descending = descending
                    },
                )
            }
            }
            }
            }
        }
    }
}

/** Where a menu hanging off the sort button's right edge goes. */
/**
 * Opens whatever the tile stands for.
 *
 * The grid holds playlists, albums and, under the artists chip, artists. The
 * first two are track lists and open the same way; an artist is a page of its
 * own, and the only thing that knows which is which is the URI.
 */
private fun open(
    item: CatalogPlaylist,
    artists: List<dev.lelonio.square.data.SearchItem>,
    onOpenPlaylist: (CatalogPlaylist) -> Unit,
    onOpenArtist: (dev.lelonio.square.data.SearchItem) -> Unit,
) {
    val artist = artists.firstOrNull { it.uri == item.uri }
    if (artist != null) onOpenArtist(artist) else onOpenPlaylist(item)
}

@Composable
private fun Header(
    count: Int,
    layout: Layout,
    order: Order,
    filter: Filter,
    /** Whether the podcast chip has anything under it. */
    hasPodcasts: Boolean = false,
    backdrop: Backdrop,
    topPadding: Dp,
    onLayout: (Layout) -> Unit,
    onOrder: (Order) -> Unit,
    onFilter: (Filter) -> Unit,
    /** The sort, at the end of the chips' row. */
    sort: @Composable () -> Unit,
    canEdit: Boolean,
    onCreatePlaylist: () -> Unit,
    onOpenRecap: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = topPadding),
    ) {
        // Laid out as every main tab's heading is (see TabHeader): the title
        // in the wordmark's letters where the wordmark stands on the home
        // page, the count over it where the account is there.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 20.dp, top = 18.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                // Counting whatever the chips are showing, and saying so: the
                // same number labelled "playlists" under the albums chip is a
                // line that contradicts the screen it sits on.
                Text(
                    stringResource(filter.count, count),
                    style = MaterialTheme.typography.labelLarge,
                    color = InkDim,
                )
                Box(
                    Modifier
                        .padding(top = 10.dp)
                        .height(44.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    dev.lelonio.square.ui.components.SquareTitle(
                        stringResource(R.string.library),
                        height = dev.lelonio.square.ui.components.TITLE_HEIGHT,
                        modifier = Modifier.offset(y = -dev.lelonio.square.ui.components.TITLE_HEIGHT * 0.15f),
                    )
                }
            }

            // Upstream's blend group: a pressed button swells into its
            // neighbour and the two melt like drops.
            dev.lelonio.square.ui.glass.GlassBlendGroup(backdrop = backdrop) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onOpenRecap != null) {
                        LiquidButton(
                            onClick = onOpenRecap, backdrop = backdrop,
                            modifier = Modifier.padding(end = 8.dp).size(42.dp),
                            contentHeight = 42.dp, contentPadding = 0.dp,
                        ) {
                            Icon(PhosphorIcons.Regular.ChartBar,
                                contentDescription = stringResource(R.string.recap_title),
                                tint = Ink, modifier = Modifier.size(20.dp))
                        }
                    }

                    // Only where a playlist can actually be made: on a source with no
                    // account signed in, a plus that always failed would be worse than
                    // no plus at all.
                    if (canEdit) {
                        LiquidButton(
                            onClick = onCreatePlaylist,
                            backdrop = backdrop,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(42.dp),
                            contentHeight = 42.dp,
                            contentPadding = 0.dp,
                        ) {
                            Icon(
                                PhosphorIcons.Regular.Plus,
                                contentDescription = stringResource(R.string.new_playlist),
                                tint = Ink,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    // One button that swaps between the two arrangements rather than a
                    // pair of them: with two options, a toggle showing the *other* one
                    // is both smaller and unambiguous.
                    LiquidButton(
                        onClick = { onLayout(if (layout == Layout.GRID) Layout.LIST else Layout.GRID) },
                        backdrop = backdrop,
                        modifier = Modifier.size(42.dp),
                        contentHeight = 42.dp,
                        contentPadding = 0.dp,
                    ) {
                        Icon(
                            if (layout == Layout.GRID) PhosphorIcons.Regular.ListBullets
                            else PhosphorIcons.Regular.SquaresFour,
                            contentDescription = stringResource(R.string.change_layout),
                            tint = Ink,
                            modifier = Modifier.size(20.dp),
                        )
                    }
            }
            }
        }

        // The chips say what is being shown, the whole width to themselves:
        // the sort went up beside the other buttons, since it is a choice made
        // once and then left alone, and the chips need the room.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Scrolled sideways rather than squeezed, edge to edge, and fading
            // out where it runs on under the sort button (#166).
            val chipsScroll = rememberScrollState()
            Row(
                Modifier
                    .weight(1f)
                    .then(dev.lelonio.square.ui.components.SideScrollNoBack)
                    .horizontalEdgeFade(chipsScroll)
                    .horizontalScroll(chipsScroll)
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
            Filter.entries.filter { it != Filter.PODCASTS || hasPodcasts }.forEach { entry ->
                dev.lelonio.square.ui.components.FilterChip(
                backdrop = backdrop,
                    label = stringResource(entry.label),
                    selected = entry == filter,
                    onClick = { onFilter(entry) },
                )
            }
            }
            sort()
        }
    }
}

@Composable
private fun GridTile(
    playlist: CatalogPlaylist,
    pinned: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onUnfollow: (() -> Unit)? = null,
    onHideArtwork: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.pressable(onClick, onLongClick = onLongClick)) {
            Artwork(
                url = playlist.artworkUrl,
                title = playlist.name,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .softShadow(RoundedCornerShape(20.dp), elevation = 18.dp, spot = 0.4f),
                corner = 20.dp,
                decodeSize = 220.dp,
            )
            Row(
                Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pinned) PinMark(Modifier.padding(end = 6.dp))
                Text(
                    playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (playlist.isArtist) ArtistArtworkActions(onUnfollow, onHideArtwork)
    }
}

@Composable
private fun ListRow(
    playlist: CatalogPlaylist,
    pinned: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onUnfollow: (() -> Unit)? = null,
    onHideArtwork: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .pressable(
                    onClick,
                    shape = RoundedCornerShape(16.dp),
                    pressedScale = 0.98f,
                    onLongClick = onLongClick,
                )
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                url = playlist.artworkUrl,
                title = playlist.name,
                modifier = Modifier
                    .size(52.dp)
                    .softShadow(RoundedCornerShape(14.dp), elevation = 10.dp),
                corner = 14.dp,
                decodeSize = 52.dp,
            )
            Text(
                playlist.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 16.dp)
                    .weight(1f),
            )
            if (pinned) PinMark()
        }
        if (playlist.isArtist) ArtistArtworkActions(onUnfollow, onHideArtwork)
    }
}

@Composable
private fun ArtistArtworkActions(
    onUnfollow: (() -> Unit)?,
    onHideArtwork: (() -> Unit)?,
) {
    if (onUnfollow == null && onHideArtwork == null) return
    Row(
        Modifier.fillMaxWidth().padding(start = 2.dp, top = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onUnfollow != null) {
            Text(
                "Takibi bırak",
                modifier = Modifier.clickable(onClick = onUnfollow),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
            )
        }
        if (onHideArtwork != null) {
            Text(
                "Görseli gizle",
                modifier = Modifier.clickable(onClick = onHideArtwork),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** The quiet mark on a pinned row. Small: the position is the message. */
@Composable
private fun PinMark(modifier: Modifier = Modifier) {
    Icon(
        PhosphorIcons.Fill.PushPin,
        contentDescription = stringResource(R.string.pinned),
        tint = InkDim,
        modifier = modifier.size(14.dp),
    )
}

/** A glass pill, for the handful of places that need a button at all. */
@Composable
private fun GlassAction(label: String, backdrop: Backdrop, onClick: () -> Unit) {
    LiquidButton(
        onClick = onClick,
        backdrop = backdrop,
        contentHeight = 50.dp,
        contentPadding = 26.dp,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = Ink)
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

/** A harder film for the chip that is on, matching the home page. */
private val SelectedFilm = Color.White.copy(alpha = 0.26f)

/**
 * The artists the account follows, along the top of the library.
 *
 * Round, and in a row that scrolls sideways: it is the shape Spotify made mean
 * "a person" and the one that keeps a long list from pushing the playlists off
 * the screen. Part of the list rather than pinned above it, so it scrolls away
 * with everything else — a shelf that will not leave is a shelf in the way.
 */
@Composable
private fun ArtistShelf(
    artists: List<dev.lelonio.square.data.SearchItem>,
    onOpen: (dev.lelonio.square.data.SearchItem) -> Unit,
) {
    val uniqueArtists = remember(artists) { artists.distinctBy { it.uri } }
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(
            stringResource(R.string.artists_you_follow),
            style = MaterialTheme.typography.titleSmall,
            color = Ink,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        )
        val uniqueArtists = remember(artists) { artists.distinctBy { it.uri } }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(uniqueArtists, key = { "artist_${it.uri}" }) { artist ->
                Column(
                    Modifier
                        .width(76.dp)
                        .pressable({ onOpen(artist) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Artwork(
                        url = artist.artworkUrl,
                        title = artist.title,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .softShadow(CircleShape, elevation = 10.dp),
                        corner = 36.dp,
                        decodeSize = 72.dp,
                    )
                    Text(
                        artist.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

/** Out past [horizontal] of the padding it was laid out in, on both sides. */
private fun Modifier.bleed(horizontal: androidx.compose.ui.unit.Dp): Modifier =
    layout { measurable, constraints ->
        val extra = horizontal.roundToPx()
        val placeable = measurable.measure(
            constraints.copy(
                minWidth = constraints.minWidth + 2 * extra,
                maxWidth = constraints.maxWidth + 2 * extra,
            ),
        )
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
    }

/**
 * How far the list has gone under the header, 0 at the top and 1 once it has
 * scrolled [FADE_DISTANCE_PX]: the home page's measure.
 */
private fun scrolledAway(index: Int, offset: Int): Float =
    if (index > 0) 1f else (offset / FADE_DISTANCE_PX).coerceIn(0f, 1f)

/**
 * The list fading out as it passes under the chips, as the home page's does:
 * a mask over its top [FADE_FRACTION], coming in as it scrolls. Read while
 * drawing, so the scroll does not recompose the page.
 */
private fun Modifier.topFade(
    enabled: Boolean = true,
    amount: () -> Float,
): Modifier = if (!enabled) this else this
    .graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val a = amount()
        if (a > 0.01f) {
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Transparent,
                    (FADE_FRACTION * a) to Color.Black,
                ),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
        }
    }

/** The home page's: the fade's depth as a share of the list, and how soon it comes in. */
private const val FADE_FRACTION = 0.045f
private const val FADE_DISTANCE_PX = 140f

/** A working, editable playlist blend; the source lists come from both listeners. */
@Composable
private fun BlendEntry(
    onCreateBlend: (suspend (String) -> CatalogPlaylist)?,
    onOpenPlaylist: (CatalogPlaylist) -> Unit,
    onOpenBlend: (String, String) -> Unit,
    displayName: String,
    avatarUrl: String?,
    showPlaylists: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { dev.lelonio.square.data.BlendRepository() }
    var dialogOpen by remember { mutableStateOf(false) }
    var inviteInput by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var blends by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var membersById by remember { mutableStateOf(emptyMap<String, List<String>>()) }
    var ownersById by remember { mutableStateOf(emptyMap<String, String>()) }
    var selectedBlend by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deleteTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deletingBlend by remember { mutableStateOf(false) }
    var sharedTracks by remember { mutableStateOf(emptyList<dev.lelonio.square.data.BlendRepository.SharedTrack>()) }

    LaunchedEffect(repository) {
        val registration = repository.observeMyBlends(
            onChange = { blends = it },
            onError = { error = it.message ?: "Blend listesi yüklenemedi." },
        )
        try {
            awaitCancellation()
        } finally {
            registration.remove()
        }
    }

    LaunchedEffect(selectedBlend?.first) {
        val blendId = selectedBlend?.first ?: return@LaunchedEffect
        val registration = repository.observeTracks(
            blendId = blendId,
            onChange = { sharedTracks = it },
            onError = { error = it.message ?: "Blend şarkıları yüklenemedi." },
        )
        try {
            awaitCancellation()
        } finally {
            registration.remove()
        }
    }

    val blendIds = blends.map { it.first }
    DisposableEffect(blendIds) {
        val registrations = blends.map { (blendId, _) ->
            repository.observeBlend(
                blendId = blendId,
                onChange = { document ->
                    if (document == null) {
                        // A remote owner deleted this Blend; remove this member's stale library reference.
                        scope.launch { runCatching { repository.removeMyBlendReference(blendId) } }
                        membersById = membersById - blendId
                        ownersById = ownersById - blendId
                        blends = blends.filterNot { it.first == blendId }
                        return@observeBlend
                    }
                    ownersById = ownersById + (blendId to document["ownerUid"]?.toString().orEmpty())
                    val names = (document["members"] as? List<*>).orEmpty()
                        .mapNotNull { member ->
                            (member as? Map<*, *>)?.get("displayName")?.toString()
                                ?.takeIf { it.isNotBlank() }
                        }.distinct()
                    membersById = membersById + (blendId to names)
                },
                onError = { error = it.message ?: "Blend üyeleri yüklenemedi." },
            )
        }
        onDispose { registrations.forEach { it.remove() } }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { dialogOpen = true }
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_blend),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stringResource(R.string.blend), style = MaterialTheme.typography.titleMedium)
                Text("Ortak çalma listelerin", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (showPlaylists) {
            blends.forEach { (blendId, name) ->
                val memberNames = membersById[blendId].orEmpty()
                val blendTitle = if (memberNames.size >= 2) {
                    memberNames.joinToString(" ve ") + " Blend"
                } else {
                    name
                }
                val playlist = CatalogPlaylist(
                    uri = dev.lelonio.square.data.BlendRepository.playlistUri(blendId),
                    name = blendTitle,
                    artworkUrl = null,
                    subtitle = memberNames.takeIf { it.isNotEmpty() }?.joinToString(" · ")
                        ?: "Ortak çalma listesi",
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        ListRow(
                            playlist = playlist,
                            pinned = false,
                            onClick = { onOpenPlaylist(playlist) },
                            onLongClick = null,
                        )
                    }
                    if (repository.isCurrentUserOwner(ownersById[blendId])) {
                        androidx.compose.material3.TextButton(
                            enabled = !deletingBlend,
                            onClick = { deleteTarget = blendId to name },
                        ) { Text("Sil", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
    
        }
    }

    deleteTarget?.let { (blendId, name) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!deletingBlend) deleteTarget = null },
            title = { Text("Blend'i herkes için sil?") },
            text = { Text("\"$name\" ve içindeki tüm ortak şarkılar iki tarafın kitaplığından kaldırılacak. Bu işlem geri alınamaz.") },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = !deletingBlend,
                    onClick = {
                        scope.launch {
                            deletingBlend = true
                            val result = runCatching { repository.deleteBlendForEveryone(blendId) }
                            deletingBlend = false
                            result.onSuccess {
                                blends = blends.filterNot { it.first == blendId }
                                membersById = membersById - blendId
                                ownersById = ownersById - blendId
                                deleteTarget = null
                                if (selectedBlend?.first == blendId) selectedBlend = null
                            }.onFailure {
                                error = it.message ?: "Blend silinemedi."
                                deleteTarget = null
                            }
                        }
                    },
                ) { Text(if (deletingBlend) "Siliniyor…" else "Herkes için sil") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    enabled = !deletingBlend,
                    onClick = { deleteTarget = null },
                ) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    selectedBlend?.let { (blendId, name) ->
        val memberNames = membersById[blendId].orEmpty()
        val blendTitle = if (memberNames.size >= 2) {
            memberNames.joinToString(" ve ") + " Blend"
        } else {
            name
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                selectedBlend = null
                sharedTracks = emptyList()
            },
            title = { Text(blendTitle) },
            text = {
                Column {
                    Text(
                        membersById[blendId]?.takeIf { it.isNotEmpty() }
                            ?.joinToString(" · ") ?: "Ortak üyeler yükleniyor…",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkDim,
                    )
                    Text(
                        if (sharedTracks.isEmpty()) "Henüz ortak şarkı yok."
                        else "Ortak şarkılar · ${sharedTracks.size}",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 10.dp, bottom = 8.dp),
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(sharedTracks, key = { it.id }) { track ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                                Text(track.name, style = MaterialTheme.typography.bodyMedium)
                                Text(track.artist, style = MaterialTheme.typography.bodySmall, color = InkDim)
                            }
                        }
                    }
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Row {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            selectedBlend = null
                            sharedTracks = emptyList()
                        },
                    ) { Text(stringResource(R.string.cancel)) }
                    androidx.compose.material3.TextButton(
                        enabled = sharedTracks.isNotEmpty(),
                        onClick = {
                            selectedBlend = null
                            sharedTracks = emptyList()
                            onOpenBlend(blendId, blendTitle)
                        },
                    ) { Text("Oynatıcıda aç") }
                }
            },
        )
    }

    if (dialogOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!creating) dialogOpen = false },
            title = { Text("Flixmode Blend") },
            text = {
                Column {
                    Text("Yeni bir ortak liste oluştur veya arkadaşının davet bağlantısını buraya yapıştır.")
                    androidx.compose.material3.OutlinedTextField(
                        value = inviteInput,
                        onValueChange = { inviteInput = it; error = null },
                        enabled = !creating,
                        singleLine = true,
                        label = { Text("Davet bağlantısı") },
                        placeholder = { Text("flixmode://blend/...") },
                    )
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Row {
                    androidx.compose.material3.TextButton(
                        enabled = !creating && inviteInput.isNotBlank(),
                        onClick = {
                            scope.launch {
                                creating = true
                                error = null
                                try {
                                    repository.accept(inviteInput, displayName, avatarUrl)
                                    inviteInput = ""
                                    dialogOpen = false
                                } catch (failure: Exception) {
                                    error = failure.message ?: "Davet kabul edilemedi."
                                } finally { creating = false }
                            }
                        },
                    ) { Text("Daveti kabul et") }
                    androidx.compose.material3.TextButton(
                        enabled = !creating,
                        onClick = {
                            scope.launch {
                                creating = true
                                error = null
                                try {
                                    val invite = repository.create(displayName, avatarUrl)
                                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_TEXT, invite.deepLink)
                                    }
                                    context.startActivity(android.content.Intent.createChooser(send, "Blend davetini paylaş"))
                                    dialogOpen = false
                                } catch (failure: Exception) {
                                    error = failure.message ?: "Blend oluşturulamadı."
                                } finally { creating = false }
                            }
                        },
                    ) {
                        if (creating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("Blend oluştur")
                    }
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { if (!creating) dialogOpen = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
