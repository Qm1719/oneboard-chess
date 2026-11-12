# Third-party notices — OneBoard Chess

The app is GPL-3.0-or-later (see `LICENSE`). This file lists third-party material and its licence.
T25 completes it (libraries, Stockfish and network files, puzzles, music, sounds).

## Chess piece symbols (T09)

The pieces on the board are the Unicode characters U+265A–U+265F (black king … black pawn) drawn
with the text font of the device, followed by U+FE0E to force the text form. The app bundles no
piece image and no font, so no third-party piece artwork or font file ships in the APK. The glyph
style is the one used by the earlier engine's GUI (`submission v5/engine/gui.py`). How the symbols
look depends on the font the device provides (Noto Sans Symbols on Android).

## Lichess puzzle database (T13)

`app/src/main/assets/puzzles/puzzles_v1.csv` is a subset of 3,996 rows of the Lichess puzzle
database (`https://database.lichess.org/lichess_db_puzzle.csv.zst`, file of 2026-11-01), released
by lichess.org under Creative Commons CC0 1.0. Columns and lines are unchanged except that the
`DailyDate` column is dropped. How the subset is built: `tools/puzzles/README.md`.
