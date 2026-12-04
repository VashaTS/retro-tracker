# Retro Tracker

An endless, fully offline chiptune radio for Android. Every song (melody, chords, bass, drums, title and
credits) is composed and synthesised on the phone while it plays. The app has **no INTERNET permission**.

Inspired by the "24/7 music radio" web toy at keygen.zip, which has been flagged by browser security
warnings because of its name. This is an **independent, clean-room re-implementation in Kotlin**: it does not
contain, bundle or translate any of that site's code, data tables, fonts or images (the site's code is marked
"All rights reserved. Not licensed for reuse"). Only the general idea is shared: procedurally composed
tracker-style music with a retro "intro" look.

- Package: `pl.vashats.retrotracker`
- minSdk 24 (Android 7.0), target/compile SDK 36
- UI: English, with a Polish translation (follows the system language)

## Features

- **GENERATE**: a brand-new song from a random 60-bit seed ("a song nobody has heard").
- **LIVE**: an offline "station". Every UTC hour has its own chain of songs derived from the hour number,
  so every phone running the app plays the same song at the same moment, with no server.
- **Serials**: each song has a serial such as `7K2QM-0XH4D-Z81CA`. Copy it to keep a song, or enter
  one to hear exactly that song again. You can also share text containing a serial to the app.
- **BACK** goes through the last 50 songs.
- **SAVE .WAV** renders the current song to a 44.1 kHz stereo WAV file and opens the share sheet.
- Plays in the background: a media-playback foreground service with Stop/Next in the notification.
  It pauses on audio focus loss and when headphones are unplugged.
- Visuals: animated plasma, starfield, tunnel, rain or fire backdrops that pulse with the music;
  a colour-cycling logo; an oscilloscope with per-channel VU meters; and a sine scroller.
  Seven colour themes. Keyboard shortcuts: space (play/stop), G (generate), L (live), [ ] (volume).

## How the music is made

Everything lives in `app/src/main/java/pl/vashats/retrotracker/music` (pure Kotlin, no Android deps):

1. `Rng`: SplitMix64. A song is a pure function of its seed, and generation is deterministic.
2. `SongGenerator` picks:
   - a tempo (115 to 170 bpm, mostly around 125 to 140);
   - a tracker tick rate (3, 4 or 6 ticks per row, which sets the arpeggio speed);
   - a key and mode (minor, harmonic minor, dorian, phrygian, major, mixolydian, lydian);
   - two 4-chord progressions (triads, sus2/sus4 and 7ths);
   - a song form: intro, theme, hook, break, theme, hook, an optional lifted hook, then a fading outro.
3. The lead melody is an 8-bar phrase built from a 2-bar motif: the motif, a variation, the motif again,
   then a cadence that lands on a chord tone. Strong beats are snapped to chord tones, and a few notes
   slide (portamento). The hook has its own motif.
4. The other channels are:
   - a ping-pong **echo** of the lead (2, 3 or 6 rows later);
   - an **arp** channel, either the classic tracker 0xy arpeggio (one note, pitch cycling chord tones
     every tick) or rolling 16th/8th arpeggios;
   - **bass** patterns (pump, offbeat, rolling, drive, gallop, walk);
   - a 3-voice **pad** (PWM or filtered saw);
   - **kick, snare, hat and crash**, with fills every 8 bars and snare rolls into drops.
5. `Sound` designs the instruments: pulse leads (12.5/25/50 % duty with PWM), saw or "flute"
   (stepped chip triangle) leads, pulse/saw/triangle bass and synthetic drums. No samples are used.
6. `SongRenderer` is a small tracker-style synth with one monophonic voice per channel (11 channels).
   It has an ADSR envelope; arpeggio, vibrato, slide, PWM and pitch-drop at control rate; polyBLEP
   band-limited pulse/saw; noise drums; one-pole filters; a dotted-eighth ping-pong delay; and a soft
   clipper. The output is 44.1 kHz stereo float, streamed to `AudioTrack` by `audio/Radio`.

**Compared to the original site:** the site composes FastTracker-style `.xm` modules in a web worker and
plays them through an AudioWorklet. Its generator uses statistically derived tables (tempo, mode and
chord-transition weights) and many more stylistic rules, plus extras like a chat, shared song pages
and .xm downloads. Retro Tracker keeps the same spirit: tracker channels, 16th-note rows, tick
arpeggios, pulse/PWM chip sounds, a lead with echo, pads, drums, a 24/7 station plus generate-on-demand,
shareable serials and demo-style visuals. Its composition rules and synth are original, so the songs
sound similar in genre but are not the same songs, and the app does not export `.xm`.

## Build

```
export JAVA_HOME=/path/to/jdk-17
./gradlew :app:testReleaseUnitTest :app:assembleRelease
```

Release signing reads `keystore.properties` (git-ignored) with `storeFile`, `storePassword`, `keyAlias`
and `keyPassword`. Without it, the release build is unsigned.

The unit tests check that:
- the same seed gives bit-identical audio;
- different seeds give different songs;
- the output is non-silent, has no NaN and stays within range;
- 300 random seeds produce sane songs;
- serials round-trip and reject typos;
- the station is deterministic;
- the WAV header is valid.

## Licenses

- App code: © 2026 Szymon Marciniak (VashaTS). All rights reserved unless a license file says otherwise.
- Font **VT323** by Peter Hull (The VT323 Project Authors), SIL Open Font License 1.1, bundled as
  `app/src/main/res/font/vt323.ttf`. License text: `third_party/VT323-OFL.txt`.
- AndroidX Core and Activity: Apache License 2.0.
- No code, data, fonts or images from keygen.zip are included.
