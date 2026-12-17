# Bodo Keyboard — TODO

Issues found in a full audit of the project (2026-12-16). Ordered by priority.
Line numbers are from the original audit and may have drifted; search by the quoted names.

Severity: 🔴 critical · 🟠 functional bug · 🟡 build / release / compliance · ⚪ minor

---

## 🔴 Critical

### 1. Signing key rotation follow-up
- [ ] Back up `app/bodokeyboard-release.keystore` and `.env` somewhere safe outside the repo. Losing either one means you can never ship an update.
- [ ] Anyone with an existing clone must re-clone, or reset to the new `main`. Old clones and forks still contain the old key; GitHub support can purge any cached copies of the old commits.
- [ ] If a build signed with the old key was ever published, use Play App Signing's key upgrade so existing installs can update.

**Why:** the old keystore and its password leaked through git history. History has been purged, a new keystore generated, and signing secrets moved to the gitignored `.env` (see [.env.example](../.env.example)), but copies of the old key may survive outside this repo.

### 2. Some settings do nothing
The keyboard reads `haptic`, `sound`, `height`, `suggestions`, `auto_caps` and `learn_words`. The settings below are saved in [SettingsScreen.kt:88-103](../app/src/main/java/com/loony/bodokeyboard/ui/settings/SettingsScreen.kt#L88-L103) but nothing reads them yet:

- [ ] `popup_preview`: gate the key popup in `KeyButton`.
- [ ] `double_space_period`: gate the double-space branch in `BodoIME`.
- [ ] `next_word_suggestions`: implement the feature or remove the toggle.
- [ ] `show_hints`: pass it into `KeyboardRows(showHints = …)`.
- [ ] Add every new key to `prefListener` / `loadSettings` in `BodoIME`.

---

## 🟠 Functional bugs

### Typing

- [ ] **Double-space after Devanagari.** Vowel signs (e.g. `ा`) aren't counted as letters, so double-space doesn't work after most Bodo words. Consider inserting `।` instead of `.` in Bodo mode.
- [ ] **Space-bar cursor drag can split emoji.** `moveCursor` moves by UTF-16 units, so it can land inside a surrogate pair. Step by grapheme cluster instead.
- [ ] **Word delete stops only at spaces.** `BACKSPACE_WORD` ignores newlines as word boundaries.
- [ ] **Enter ignores `IME_FLAG_NO_ENTER_ACTION`.** It should insert a newline when that flag is set.

### Suggestions and learning

- [ ] **The English word list is never used.** English mode suggests Bodo transliterations, and an empty field always shows three Bodo words. Use `englishWordList` in English mode.
- [ ] **`english_words.txt` has 69 duplicate entries.** Dedupe it.
- [ ] **`bodo_words.txt` is tiny** (162 words). Expand it.
- [ ] **Unused database methods.** `updateRule`, `deleteRule` and `getAllRules` are never called. `updateRule` would also crash on a `UNIQUE` conflict. Delete them, or use them if a Personal dictionary screen is built (its Settings row is hidden for now).

### GIFs

- [ ] **Search text isn't URL-encoded.** URL-encode the query (`URLEncoder.encode(query, "UTF-8")`) ([KeyboardViewModel.kt:122](../app/src/main/java/com/loony/bodokeyboard/viewmodel/KeyboardViewModel.kt#L122)).
- [ ] **Connections aren't closed.** Call `connection.disconnect()` in a `finally` block, in both `fetchGifs` and `downloadGif`.
- [ ] **Failed downloads leave a partial file** that is then served forever. Download to a temp file and rename it on success.
- [ ] **The GIF cache is never cleaned up.** Add a size or age limit for `cacheDir/gifs`.
- [ ] **GIF search keyboard is limited.** It has no space key and is lowercase only.

### Emoji

- [ ] **Skin tones are offered on every emoji.** Long-pressing 🍕 creates broken sequences ([EmojiKeyboard.kt:586](../app/src/main/java/com/loony/bodokeyboard/ui/emoji/EmojiKeyboard.kt#L586)). Only offer them for emoji that support skin tones, and handle VS16 (`U+FE0F`) and ZWJ sequences correctly.
- [ ] **Newer emoji show as blank boxes on older devices.** Emoji from Unicode 14–15 (🫨, 🫵, 🫤…) need newer Android than the app's minimum (API 24). Add `androidx.emoji2`, or filter them out by API level.
- [ ] **Search matches too much and runs too often.** It recomputes on every redraw and uses substring matching, so "a" matches almost everything. Wrap it in `remember(searchQuery)` and prefer prefix matching.
- [ ] **Duplicate keyword entries.** Some `EMOJI_KEYWORDS` lists contain the same emoji twice (e.g. "smile"), which inflates search scores.

### "Try It" preview screen ([PreviewScreen.kt](../app/src/main/java/com/loony/bodokeyboard/ui/preview/PreviewScreen.kt))

- [ ] **Suggestions lag one keystroke.** They're computed from the old `text`.
- [ ] **Backspace splits emoji.** It uses `dropLast(1)`. Use a `BreakIterator`, as the keyboard does.
- [ ] **Transliteration replaces the wrong amount of text.** It uses the Latin buffer length instead of the length of the Devanagari already shown.
- [ ] **Bottom padding is doubled.** `navigationBarsPadding()` adds padding inside a `Scaffold` that already pads.

### Settings and setup

- [ ] **Check the `bodokey.app` links.** The privacy and feedback links point to that domain; confirm it exists and serves a real privacy policy (the Play Store requires one for keyboards).
- [ ] **Version is hardcoded.** Read it from `BuildConfig.VERSION_NAME` instead of `"1.0.0"` (the build says `1.0`).

---

## 🟡 Build, release and compliance

- [ ] **Unsigned AAB.** `build-release.sh --aab` still produces an unsigned bundle. Sign it with `jarsigner` using the `.env` secrets, or add a Gradle `signingConfig` that reads them.
- [ ] **No minification.** Turn on `isMinifyEnabled` and `isShrinkResources` for release. `material-icons-extended` without R8 inflates the APK considerably. Add keep rules for kotlinx-serialization.
- [ ] **Giphy key and attribution.** The `GIPHY_API_KEY` in BuildConfig can be pulled out of the APK; use a restricted key or a proxy. Add the "Powered by GIPHY" credit that Giphy requires.
- [ ] **Network-access disclosure.** An internet-capable keyboard must disclose in its privacy policy that GIF search queries are sent to Giphy.
- [ ] **Dependencies:**
  - [ ] Move `lifecycle-service` and `kotlinx-serialization-json` into `libs.versions.toml`.
  - [ ] Remove `lifecycle-service` and `appcompat` if they're unused.
  - [ ] Update kotlinx-serialization (1.6.3) and the Compose BOM (2025.02.00) to match Kotlin 2.3 / AGP 9.2.
  - [ ] Remove the unused `[plugins]` aliases from the catalog.
  - [ ] Apply the 6 `GradleDependency` and 5 `NewerVersionAvailable` lint suggestions.
- [ ] **Themes.** `themes.xml` still has the template purple/teal `Theme.MaterialComponents` theme. Switch to a plain `android:Theme.Material.NoActionBar` (lets you drop the `material` dependency).
- [ ] **Tests.** `TransliterationEngine` now has unit tests. Still missing: `KeyboardViewModel.updateEditorInfo` (email/password/no-suggestion detection), which needs Robolectric because `EditorInfo` is an Android class. Delete the placeholder `ExampleUnitTest`/`ExampleInstrumentedTest`.

---

## ⚪ Minor

- [ ] **Seed data needs a native speaker's review.** `w` maps to `ो` in `nwng→नों` but to `ु` in `hwn→हुन` and `gwdan→गुदान`. `labw→लाबों` adds an anusvara not in the input. `zau→जाउ` vs `rao→राव` is inconsistent ([TransliterationDatabase.kt](../app/src/main/java/com/loony/bodokeyboard/transliteration/TransliterationDatabase.kt), `seedInitialRules`).
- [ ] **Launcher icon artwork** (`IconLauncherShape` lint). The legacy PNG icons fill the whole square; this needs redrawn artwork with transparent margins, ideally as an adaptive icon (`mipmap-anydpi-v26`).
