# Sonique

A personal Android music player. Version 1 plays YouTube Music: search, play, a queue with
"radio" songs after the one you pick, background playback with notification and lock-screen
controls, a mini player and a liked-songs list. There is no Google sign-in.

**Clips** (Library > New clip): cut a part out of an audio file on the phone, fade its ends, and set it as the
ringtone, notification sound or alarm (Android 10 or newer). Songs can also be downloaded from Jamendo, where the
artist and licence allow it, after pasting your own Jamendo Client ID into the app. YouTube Music songs can't be
clipped.

## How it is put together

- **One player.** `PlaybackService` runs Media3 ExoPlayer inside a `MediaSessionService`, so
  playback carries on in the background and shows the system media controls.
- **Pluggable sources** (`source/MusicSource.kt`). Every song is a `Track` whose id starts with
  its source, such as `yt:<videoId>`. The player asks for `sonique://<source>/<id>` and
  `SoniqueDataSource` asks that source for the audio only when it is needed.
  - `StreamingSource`: audio that Sonique plays itself. YouTube Music now; phone files,
    Audius and Jamendo can be added the same way.
  - `RemoteControlledSource`: music that plays in another app and is only controlled from
    Sonique. A Spotify source would go here later. It needs Spotify Premium and the Spotify
    app, and uses Spotify's App Remote SDK.
- **YouTube Music** comes from [InnerTubeX](https://github.com/MetrolistGroup/innertubex), the
  library Metrolist uses. Sonique asks for direct audio streams without a PO token and falls back
  to another client when that fails.
- **Liked songs, playlists and the queue** are kept in small JSON files in the app's private storage.
- **Look and motion** follow the shared app design system (`ui/theme`). Icons are Material Symbols Rounded
  (Apache-2.0, `licenses/material-symbols`).

## Licence

Sonique is GPL-3.0, because InnerTubeX is GPL-3.0 and Sonique ships it inside the APK.
In practice: anyone you give the APK to may ask for the source, and this repository already
provides it. Any fork or copy must stay GPL-3.0.

## Caveat

Playing YouTube Music this way is against YouTube's terms and breaks whenever YouTube changes
things. Expect to update InnerTubeX now and then. Don't sign in with a Google account you
care about.

## Building and releasing

- CI (`.github/workflows/android-ci.yml`) runs the unit tests and builds a debug APK on every
  push to `main` or `feat/**`.
- Release (`.github/workflows/release.yml`): push a `v1.2.3` tag or run the workflow by hand.
  It needs the secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`,
  and optionally `STORE_DISPATCH_TOKEN` to refresh the private app store straight away.
