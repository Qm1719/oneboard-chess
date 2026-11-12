# Included music — licences

The tracks in this folder play with no permission and no network (AC-20). `tracks.json` lists every
file with its title, artist, licence id, source page, attribution text and SHA-256. A unit test
(`BundledTracksManifestTest`) checks that this folder, `tracks.json` and the allowed licences agree.
Allowed licences: CC0 and CC BY (architecture.md §8.2).

| File | Title | Artist | Licence | Source |
|-|-|-|-|-|
| `dawns-break.mp3` | Dawn's Break | Shane Ivers | CC BY 4.0 | https://www.silvermansound.com/free-music/dawns-break |
| `snowdrops.mp3` | Snowdrops | Shane Ivers | CC BY 4.0 | https://www.silvermansound.com/free-music/snowdrops |
| `the_budding_of_consciousness.mp3` | The Budding of Consciousness | Yoiyami | CC0 1.0 | https://opengameart.org/content/the-budding-of-consciousness-%E2%80%93-cc0-ambient-minimalist-theme-yoiyami-blue-series-%E2%80%93-no4 |

## Attribution

Shane Ivers asks for this credit under the free licence (CC BY 4.0). The app shows it on the
"About and credits" screen:

- Music: Dawn's Break by Shane Ivers - https://www.silvermansound.com
- Music: Snowdrops by Shane Ivers - https://www.silvermansound.com

Yoiyami releases the track under CC0 and suggests the optional credit "Music by Yoiyami (CC0)",
which the app also shows.

## Changes made

CC BY 4.0 asks to indicate changes. All three files were re-encoded to 128 kbps, 44.1 kHz MP3 to
keep the app small (the originals are a 320 kbps MP3 for the two Shane Ivers tracks and a 48 kHz
WAV for Yoiyami's track). The music itself is not edited. `tracks.json` is the source of the titles
the app shows.

## Licence texts

- CC BY 4.0: https://creativecommons.org/licenses/by/4.0/ (legal code: https://creativecommons.org/licenses/by/4.0/legalcode)
- CC0 1.0: https://creativecommons.org/publicdomain/zero/1.0/ (legal code: https://creativecommons.org/publicdomain/zero/1.0/legalcode)

The licence of each track was read on its source page on 2026-11-12: the two Silverman Sound pages
say "Creative Commons CC BY 4.0 (Free Licence)"; the OpenGameArt page says "License(s): CC0".
