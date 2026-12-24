<p align="center"><img src="screens/musictv-icon.svg" width="96" height="96" alt="Music TV icon"></p>

<h1 align="center">Music TV</h1>

<p align="center"><b>Music channels, lyrics, visualisers and a party queue, made for the TV remote.</b><br>A free app for Android TV and Google TV. No account, no adverts, no tracking.</p>

<p align="center"><a href="https://torusapps.com/musictv/"><b>Download Music TV</b></a> &nbsp;·&nbsp; <a href="https://torusapps.com/apps/">All Torus apps</a> &nbsp;·&nbsp; <a href="https://torusapps.com/musictv/privacy/">Privacy policy</a></p>

<p align="center"><img src="screens/musictv-1.webp" width="32%" alt="Music TV home screen"> <img src="screens/musictv-2.webp" width="32%" alt="A song playing with its cover and lyrics"> <img src="screens/musictv-3.webp" width="32%" alt="Music channels"></p>

## What it does

- **Music channels that never stop.** A dozen ready made, from 80s Hits to Indie, plus a Christmas one in season. Make your own from any artists.
- **One button, four views.** Up on the remote changes between the cover, the lyrics, the video and a visualiser. The song carries on.
- **Lyrics you can read from the sofa.** Lines light up in time with the music, and you can nudge the timing when they're out.
- **Visualisers that follow the real sound.** Six of them, with no microphone permission and nothing that flashes.
- **A party queue.** Guests scan a code on the TV, add songs and vote for what plays next. Nothing to install.
- **Mends itself.** When the music site changes something, Music TV tries another way, fetches a signed fix, and carries on.

## Privacy at a glance

- **No account, no adverts, no trackers, no analytics.** There is no Music TV server to send anything to.
- **Your taste stays on the TV.** Mixes and suggestions are worked out there, from what you've played. History can be paused or cleared.
- **The phone page stays at home.** It works over your own Wi-Fi, only answers phones that have scanned the TV's code, and isn't running until you use it.
- **Checked, not claimed.** The [X-ray on torusapps.com](https://torusapps.com/musictv/) lists every permission, every release is checked against this code, and [SECURITY.md](SECURITY.md) says what leaves the TV and what doesn't.

## Open source

Music TV is free and open source under the [GNU GPL version 3](LICENSE), with the additional terms in [NOTICE](NOTICE). Anyone can read the code, check what it does and build it themselves.

- **Source code:** the [`MusicTV/`](MusicTV/) folder. `engine/` finds and fetches music, and `app/` is everything you see and hear.
- **Every release is checked:** the [Verify release](../../actions/workflows/verify.yml) workflow builds Music TV from this code and confirms the published APK matches it file for file (apart from its signature).
- **Forks are welcome,** but they must keep the credit "Based on Music TV by Jonathan Jackson – torusapps.com" in their About screen, use their own name and icon, and stay under GPL-3.0.
- **Questions and ideas:** [Torus Apps community](https://github.com/CustomGPTer/torus-community/discussions).

### Build it yourself

JDK 21 and the Android SDK (platform 36, build tools 35.0.0):

```
cd MusicTV
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleRelease
python3 ../.github/verify_apk.py MusicTV.apk app/build/outputs/apk/release/app-release-unsigned.apk
```

Without a `keys/keystore.properties` file the build is left unsigned. The last line compares your build with an APK downloaded from torusapps.com or the Releases page. `./gradlew :engine:test :app:testDebugUnitTest` runs the tests; they don't need the internet.

A fork that wants self-repair needs its own fix file and signing key: change `FIX_REPO` and `FIX_KEY` in `app/build.gradle.kts`.

## Download Music TV

- **Official download:** [torusapps.com/musictv](https://torusapps.com/musictv/), where you confirm you have read the note about using it within the law before the app downloads.
- **Needs:** Android TV or Google TV, Android 8 or later. It is made for a remote, not a touch screen.
- **Updates:** Music TV updates itself, or use the free [Torus Apps](https://torusapps.com/torusapps/) app, which keeps every Torus app up to date.

| Adverts | Trackers | Internet access |
| :---: | :---: | :---: |
| None | None | Yes, to find and play music |

Music TV plays music videos and songs that are free to watch on YouTube. It isn't made or approved by YouTube or Google. Full details: [privacy policy](https://torusapps.com/musictv/privacy/) and [terms of use](https://torusapps.com/musictv/terms/).

---

Music TV is developed by Jonathan Jackson, is open source under GPL-3.0, and is one of the free Android apps at [Torus Apps](https://torusapps.com/), all with no adverts and no tracking. Questions: [hello@torusapps.com](mailto:hello@torusapps.com).

If it's useful to you, you can [buy me a coffee](https://torusapps.com/coffee?from=github). Even one helps, and nothing is ever locked.
