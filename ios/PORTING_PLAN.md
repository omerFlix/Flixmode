# Flixmode iOS port — parity-first migration

The iOS app is a port of the existing Android Flixmode application, not a separate product or a visual-only remake.

## Android source of truth inspected

- Presentation and navigation: `app/src/main/java/dev/lelonio/square/ui/SquareApp.kt`, `MainViewModel.kt`, `ui/home`, `ui/library`, `ui/player`, `ui/browse`, `ui/settings`.
- Backend contract: `backend/MusicBackend.kt`.
- Spotify adapter: `backend/SpotifyBackend.kt`; account flow: `auth/SpotifyOAuth.kt`.
- YouTube Music adapter: `backend/youtube/YouTubeBackend.kt`; account flow: `backend/youtube/YouTubeAccount.kt`.
- Catalogue and search contracts: `data/Catalog.kt`, `data/SearchResults.kt`.
- Playback: `playback/PlaybackService.kt`, `playback/PlayQueue.kt`, `playback/AudioEffects.kt`, `native/src/engine.rs`, `native/src/ffi.rs`.
- Android-only integrations are visible in `AndroidManifest.xml`: Media3 service, notifications, widgets, Android Auto, package intents, foreground services, local media access and install/update flow.

## Porting rules

1. Android remains the behavioural reference. Do not replace real data with sample songs or placeholder success states.
2. Preserve the Android feature set and navigation; implement platform equivalents for iOS where Android APIs cannot be reused.
3. Keep service/domain models independent of SwiftUI and UIKit.
4. Use AVAudioSession, AVPlayer/Audio Units, MediaPlayer/Now Playing and background audio capabilities for the iOS playback layer.
5. Use Keychain for secrets/session material and AuthenticationServices for browser-based OAuth callbacks.
6. Keep Spotify and YouTube Music as separate backend adapters behind the same MusicBackend contract.
7. Port and validate one vertical slice at a time: auth → search/catalogue → queue/playback → home/library → lyrics → settings/effects → downloads/offline → platform integrations.
8. Do not mark a feature complete until its iOS implementation is wired to real backend data and tested on a device.

## Platform-specific work (not a one-to-one API translation)

- Android Jetpack Compose screens become SwiftUI views.
- Android Media3 PlaybackService becomes an iOS playback coordinator backed by AVFoundation and system Now Playing/remote commands.
- Android JNI is not an iOS ABI. The Rust crate currently exports JNI functions and uses Android audio output; it needs a separate C ABI and an iOS audio sink before it can be reused.
- Android's local-file, notification, widget, update, and background-service behaviour must be redesigned around iOS capabilities and entitlements.
- The existing YouTube extraction and Spotify access-point paths need a platform and service-terms review before being carried over. Do not assume Android binaries or Android-only libraries run on iOS.

## Current milestone

- [x] Native SwiftUI Xcode target and unsigned IPA packaging workflow.
- [x] Platform-neutral catalogue/search/home/lyrics/playback contracts mirroring Android data types.
- [ ] Replace the temporary sample-data home screen with real backend-driven views.
- [ ] Implement and test Spotify account flow.
- [ ] Implement and test YouTube Music guest/account flows.
- [ ] Implement AVFoundation playback and background audio.
- [ ] Port the remaining Android screens and settings with feature parity.
- [ ] Device validation and signed sideloading package.
