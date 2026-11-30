# Material Color Utilities (copied source)

`app/src/main/java/io/github/brealorg/subshell/colorutil/` is a copy of the
Kotlin port of Google's Material Color Utilities:

- Source: https://github.com/material-foundation/material-color-utilities, `kotlin/`
- Commit: `0f07b68759989d4e065b806229daba6ad000695d` (2026-11-23)
- Licence: Apache License 2.0 (`LICENSE` here; each file keeps its header)

Copied: `contrast`, `dislike`, `dynamiccolor`, `hct`, `palettes`,
`temperature`, `utils` and five schemes (`SchemeTonalSpot`, `SchemeNeutral`,
`SchemeVibrant`, `SchemeExpressive`, `SchemeMonochrome`). Not copied:
`blend`, `quantize`, `score` and the other schemes.

Changed: only the package (`<name>` -> `io.github.brealorg.subshell.colorutil.<name>`)
and one comment line per file saying so, plus a file-level
`@Suppress("UNNECESSARY_NOT_NULL_ASSERTION")` on `ColorSpec2025.kt` (two `!!`
Kotlin 2 warns about; the land allows no warnings). The code itself is not
edited, so a newer copy can replace these files the same way.

Why a copy and not a dependency (#317, owner 2026-11-27): the build runs
offline with strict dependency verification; a library would bring Compose
Multiplatform artifacts to verify by hand. Material 3 carries the same code
only as `internal`, without styles or contrast.
