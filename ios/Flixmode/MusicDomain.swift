import Foundation

// These value types mirror app/src/main/java/dev/lelonio/square/data/Catalog.kt
// and SearchResults.kt. They deliberately contain no Android or SwiftUI types,
// so both service adapters and the iOS presentation layer can use one contract.

public struct CatalogArtist: Codable, Hashable, Sendable {
    public let name: String
    public let uri: String?
    public init(name: String, uri: String? = nil) {
        self.name = name
        self.uri = uri
    }
}

public struct CatalogTrack: Codable, Identifiable, Hashable, Sendable {
    public var id: String { uri }
    public let uri: String
    public let name: String
    public let artist: String
    public let artistUri: String?
    public let artists: [CatalogArtist]
    public let album: String
    public let albumUri: String?
    public let year: String
    public let releaseDate: String
    public let durationMs: Int64
    public let explicit: Bool
    public let smartRecommended: Bool
    public let artworkUrl: URL?
    public let addedAt: String?
    public let localFile: String?
    public let releasedAt: String?
    public let resumeMs: Int64
    public let played: Bool
    public let hasVideo: Bool
    public let summary: String

    public var isEpisode: Bool {
        uri.hasPrefix("spotify:episode:") || releasedAt != nil
    }

    public init(
        uri: String,
        name: String,
        artist: String,
        artistUri: String? = nil,
        artists: [CatalogArtist] = [],
        album: String = "",
        albumUri: String? = nil,
        year: String = "",
        releaseDate: String = "",
        durationMs: Int64 = 0,
        explicit: Bool = false,
        smartRecommended: Bool = false,
        artworkUrl: URL? = nil,
        addedAt: String? = nil,
        localFile: String? = nil,
        releasedAt: String? = nil,
        resumeMs: Int64 = 0,
        played: Bool = false,
        hasVideo: Bool = false,
        summary: String = ""
    ) {
        self.uri = uri
        self.name = name
        self.artist = artist
        self.artistUri = artistUri
        self.artists = artists
        self.album = album
        self.albumUri = albumUri
        self.year = year
        self.releaseDate = releaseDate
        self.durationMs = durationMs
        self.explicit = explicit
        self.smartRecommended = smartRecommended
        self.artworkUrl = artworkUrl
        self.addedAt = addedAt
        self.localFile = localFile
        self.releasedAt = releasedAt
        self.resumeMs = resumeMs
        self.played = played
        self.hasVideo = hasVideo
        self.summary = summary
    }
}

public struct CatalogPlaylist: Codable, Identifiable, Hashable, Sendable {
    public var id: String { uri }
    public let uri: String
    public let name: String
    public let artworkUrl: URL?
    public let subtitle: String?
    public let isArtist: Bool
    public let mine: Bool?

    public init(uri: String, name: String, artworkUrl: URL? = nil, subtitle: String? = nil, isArtist: Bool = false, mine: Bool? = nil) {
        self.uri = uri
        self.name = name
        self.artworkUrl = artworkUrl
        self.subtitle = subtitle
        self.isArtist = isArtist
        self.mine = mine
    }
}

public struct SearchItem: Codable, Identifiable, Hashable, Sendable {
    public var id: String { uri }
    public let uri: String
    public let title: String
    public let subtitle: String
    public let artworkUrl: URL?
}

public struct SearchResults: Codable, Sendable {
    public var tracks: [CatalogTrack] = []
    public var artists: [SearchItem] = []
    public var albums: [SearchItem] = []
    public var playlists: [SearchItem] = []
    public var videos: [CatalogTrack] = []
    public var lyricMatches: Set<String> = []
    public var podcasts: [SearchItem] = []
    public var episodes: [CatalogTrack] = []

    public var count: Int {
        tracks.count + artists.count + albums.count + playlists.count +
        videos.count + podcasts.count + episodes.count
    }

    public var isEmpty: Bool { count == 0 }
}

public struct HomeChip: Codable, Hashable, Sendable {
    public let title: String
    public let params: String?
}

public struct HomeRow: Codable, Hashable, Sendable {
    public let title: String
    public let tracks: [CatalogTrack]
    public let items: [CatalogPlaylist]
    public let strapline: String?

    public var isEmpty: Bool { tracks.isEmpty && items.isEmpty }
}

public struct HomeFeed: Codable, Sendable {
    public let rows: [HomeRow]
    public let cursor: String?
    public let chips: [HomeChip]
}

public struct LyricWord: Codable, Hashable, Sendable {
    public let startMs: Int64
    public let endMs: Int64
    public let text: String
}

public struct LyricLine: Codable, Hashable, Sendable {
    public let startTimeMs: Int64?
    public let text: String
    public let words: [LyricWord]
    public let translation: String?
}

public struct LyricsCredit: Codable, Hashable, Sendable {
    public let provider: String
    public let uploader: String?
    public let uploaderUrl: URL?
    public let maker: String?
    public let makerUrl: URL?
}

public struct Lyrics: Codable, Sendable {
    public let lines: [LyricLine]
    public let synced: Bool
    public let source: String?
    public let credit: LyricsCredit?
}

public enum MusicBackendID: String, Codable, Sendable {
    case spotify
    case youtubeMusic
}

public enum BackendAuthState: Sendable, Equatable {
    case loggedOut
    case connecting
    case loggedIn(displayName: String, avatarURL: URL?)
    case failed(message: String)
}

public enum PlaybackRepeatMode: String, Codable, Sendable {
    case off
    case context
    case track
}

public struct PlaybackSnapshot: Sendable, Equatable {
    public let currentTrack: CatalogTrack?
    public let positionMs: Int64
    public let durationMs: Int64
    public let isPlaying: Bool
    public let isShuffling: Bool
    public let repeatMode: PlaybackRepeatMode
    public let queue: [CatalogTrack]
    public let currentIndex: Int
}

// A platform-neutral contract matching the Android MusicBackend interface.
// Implementations are added independently for Spotify and YouTube Music;
// unsupported operations must return empty results rather than fake data.
public protocol MusicBackend: Sendable {
    var id: MusicBackendID { get }
    func authState() async -> BackendAuthState
    func isReady() async -> Bool
    func refreshAuth() async throws
    func logOut() async throws
    func search(query: String, offset: Int) async throws -> SearchResults
    func playlists() async throws -> [CatalogPlaylist]
    func homeFeed(cursor: String?, params: String?) async throws -> HomeFeed
    func newRows() async throws -> [HomeRow]
    func radioRows() async throws -> [HomeRow]
    func tracks(of uri: String) async throws -> [CatalogTrack]
    func lyrics(for track: CatalogTrack) async throws -> Lyrics?
}

public protocol PlaybackControlling: Sendable {
    func snapshot() async -> PlaybackSnapshot
    func play(_ tracks: [CatalogTrack], at index: Int) async throws
    func resume() async throws
    func pause() async
    func next() async throws
    func previous() async throws
    func seek(to positionMs: Int64) async throws
    func setShuffle(_ enabled: Bool) async throws
    func setRepeatMode(_ mode: PlaybackRepeatMode) async throws
}
