# Music TV security and privacy notes

These notes describe Music TV 1.0.1: what leaves the TV, what stays on it, and how the parts that talk to other things are kept safe.

## What leaves the TV

| Where to | Why | What it's told |
|---|---|---|
| YouTube and YouTube Music | To search, and to play what you chose | What a web browser would tell it: your search, the song and your internet address. Music TV never signs in. |
| LRCLIB | Lyrics | The song's name and artist |
| SponsorBlock | Parts of a video that aren't music | The first four characters of a scrambled code for the video, shared by thousands of videos |
| GitHub | The signed fix file, and newer copies of the backup engine | Nothing about you |
| torusapps.com | To see whether there's a new version, and to fetch it | Nothing about you |

There are no adverts, analytics, crash reports or accounts, and no Music TV server.

## What stays on the TV

Profiles, songs, playlists, channels, history, searches, mixes and settings are in the app's own storage, which other apps can't read. They are not encrypted by Music TV beyond what the TV itself does. PINs, and the recovery code shown once when a PIN is made, are kept only as scrambled codes. A PIN keeps a profile private from other people using the TV; it isn't protection against someone who takes the TV apart. Backups are plain files, made when you ask and once a week (which you can switch off), with history, PINs and recovery codes left out.

## Self-repair

- The fix file is a list of settings and switches, never code. It is signed with ECDSA (P-256), and the public key is built into the app. A file that doesn't pass is ignored.
- The backup engine (yt-dlp) updates itself from its own releases on GitHub.
- A repair can't change your songs, playlists or settings.

## Updates

- The list of versions on torusapps.com is signed with Ed25519, and the public key is built into the app.
- A download must match the size and SHA-256 in that list, have this app's package name, a higher version number, and be signed with the same key as the copy on the TV. Android checks the key again when it installs.
- Android asks for permission the first time. "Update by itself" can be switched off in Settings, About.

## The phone page and parties

- It's a small web server on your home network. It isn't running until you open the phone page or start a party on the TV, or once a phone is linked, and only while Music TV is open (or a party is on). It is never announced on the network.
- A phone is linked with a one-time code that changes every 10 minutes and after each use. The TV keeps only a scrambled copy of the phone's key, which lasts 30 days from the last time it was used, and you can disconnect any phone.
- Party guests get a separate key that can only search, add songs and vote. Every guest is signed out when the party ends.
- Each phone controls one profile. While that profile is locked, or another one is in use, nothing is sent to the phone and none of its buttons work.
- Your home network carries it as plain HTTP, so someone already on your Wi-Fi with the right tools could read it. It never carries your history or searches made on the TV.

## Permissions

| Permission | Why |
|---|---|
| Internet, network and Wi-Fi state | Finding and playing music, the phone page, and choosing a quality your connection can manage |
| Foreground service, media playback; wake lock | So music carries on after you leave the app |
| Notifications | The playing controls |
| Music and audio (Android 13+), storage (Android 12 and earlier) | Only asked for if you open a USB drive's music |
| Install unknown apps, update without asking | Only to install its own updates |
| TV home-screen channels | The Music TV row on the TV's home screen, which you can switch off |
| Start after a restart | Only so the daily repair check and weekly song check keep their times |

## Check the APK matches this code

Every release is checked: the **Verify release** workflow builds Music TV from this source and compares every file inside the published APK with its own build. The only files allowed to differ are the signature files, which only the original signing key can make. You can run the same check yourself with `.github/verify_apk.py`. Two small files of start-up hints (`assets/dexopt/baseline.prof` and `.profm`) are stored compressed, and the same hints compress differently on different computers, so for those the unpacked contents are compared.

## Reporting a problem

Please email **hello@torusapps.com** with "Music TV security" in the subject, rather than opening a public issue. Leave out PINs and backups. Confirmed issues are fixed and credited (with your permission) on torusapps.com.
