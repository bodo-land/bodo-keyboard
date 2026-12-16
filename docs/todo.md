# Bodo Keyboard — TODO

Issues found in a full audit of the project (2026-12-16). Ordered by priority.
Line numbers refer to the code at commit `4303336`.

Severity: 🔴 critical · 🟠 functional bug · 🟡 build / release / compliance · ⚪ minor

---

## 🔴 Critical

### 1. Release signing key has leaked
- [x] Generate a new release keystore (alias `bodo-keyboard`, RSA 4096). If an old build was ever published, use Play App Signing's key upgrade instead.
- [x] Remove the hardcoded password from [build-release.sh](../build-release.sh). Both release scripts now read signing secrets from the gitignored `.env` (template: [.env.example](../.env.example)), and `build-release.sh` passes them to `keytool`/`apksigner` through environment variables instead of command-line arguments.
- [ ] Back up `app/bodokeyboard-release.keystore` and `.env` somewhere safe outside the repo. Losing either one means you can never ship an update.
- [x] Purge `app/bodokeyboard-release.keystore` and the password from `main`'s history (`git filter-repo`) and force-push it (2026-12-16; `main` now ends at `abf7049`).
- [x] Delete `origin/toolbar-redesign`, which still held the old keystore and password (2026-12-16).
- [ ] Anyone with an existing clone must re-clone, or reset to the new `main`. Old clones and forks still contain the old key; GitHub support can purge any cached copies of the old commits.

**Why:** the keystore was committed in `b9846f5` and is still in the history of `origin/main` and `origin/toolbar-redesign`. The password committed in `build-release.sh` opens it. Anyone with repo access can sign APKs that install as updates to this app.

### 2. Transliteration mode can't be reached
- [ ] Add a toolbar button (or a long-press on the language key) that sends `TRANSLIT_TOGGLE`.
- [ ] Remove the `MODE_SWITCH` handling, or wire it to a key. Nothing sends it today.

**Where:** [BodoIME.kt:312-335](../app/src/main/java/com/loony/bodokeyboard/BodoIME.kt#L312-L335). No key or button sends `TRANSLIT_TOGGLE`, so the README's headline feature can't be used.

### 3. Most settings do nothing
The keyboard only reads `haptic`, `sound` and `height`. These are saved in [SettingsScreen.kt:88-103](../app/src/main/java/com/loony/bodokeyboard/ui/settings/SettingsScreen.kt#L88-L103) but nothing ever reads them:

- [ ] `popup_preview`: gate the key popup in `KeyButton`.
- [ ] `double_space_period`: gate the double-space branch in `BodoIME`.
- [ ] `suggestions`: initialise `viewModel.suggestionsEnabled` from it.
- [ ] `auto_caps`: gate `checkAutoCap`.
- [ ] `next_word_suggestions`: implement the feature or remove the toggle.
- [ ] `show_hints`: pass it into `KeyboardRows(showHints = …)`.
- [ ] `learn_words`: gate `learnTransliteration`. **This one is a privacy issue:** turning it off currently doesn't stop learning.
- [ ] Add every new key to `prefListener` / `loadSettings` in `BodoIME`.

### 4. Password and sensitive fields
- [ ] Don't show suggestions, and never put the typed word in the suggestion strip, when the field is a password field (`TYPE_TEXT_VARIATION_PASSWORD`, `VISIBLE_PASSWORD`, `WEB_PASSWORD`, `TYPE_NUMBER_VARIATION_PASSWORD`). Today English mode shows the word being typed, including passwords ([KeyboardViewModel.kt:374](../app/src/main/java/com/loony/bodokeyboard/viewmodel/KeyboardViewModel.kt#L374)).
- [ ] Respect `TYPE_TEXT_FLAG_NO_SUGGESTIONS`.
- [ ] Make auto-capitalize follow the field's `TYPE_TEXT_FLAG_CAP_*` flags, or use `InputConnection.getCursorCapsMode()`. Today it capitalizes the first letter of passwords ([BodoIME.kt:422-436](../app/src/main/java/com/loony/bodokeyboard/BodoIME.kt#L422-L436)).
- [ ] Never learn transliterations from password fields.

---

## 🟠 Functional bugs

### Typing

- [ ] **Email-field detection is wrong.** [KeyboardViewModel.kt:254-256](../app/src/main/java/com/loony/bodokeyboard/viewmodel/KeyboardViewModel.kt#L254-L256) treats the field's variation as bit flags when it's a single value. As a result, password, URL and name fields all get the `@` layout. Fix:
  ```kotlin
  val variation = inputType and EditorInfo.TYPE_MASK_VARIATION
  val isEmail = (inputType and EditorInfo.TYPE_MASK_CLASS) == EditorInfo.TYPE_CLASS_TEXT &&
      (variation == EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
       variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
  ```
- [ ] **Double-space adds periods by mistake.** `lastSpaceTime` is never reset when other keys are pressed, so typing "a" quickly between two spaces gives "I am a. cat" ([BodoIME.kt:257](../app/src/main/java/com/loony/bodokeyboard/BodoIME.kt#L257)). Reset it on every non-space key.
- [ ] **Double-space after Devanagari.** Vowel signs (e.g. `ा`) aren't counted as letters, so double-space doesn't work after most Bodo words. Consider inserting `।` instead of `.` in Bodo mode.
- [ ] **Backspace with text selected** deletes the character before the selection instead of the selection ([BodoIME.kt:227](../app/src/main/java/com/loony/bodokeyboard/BodoIME.kt#L227)). If the selection is non-empty, call `commitText("", 1)`.
- [ ] **Holding backspace deletes one extra character** when released. The auto-repeat loop runs, and then the click also fires on release ([KeyButton.kt:111-119](../app/src/main/java/com/loony/bodokeyboard/ui/keyboard/KeyButton.kt#L111-L119)). Skip the click if auto-repeat has started.
- [ ] **Auto-capitalize breaks transliteration.** Capital letters mean different characters there: at the start of a field `i` becomes `य` instead of `इ`, and `o` becomes `व` ([BodoIME.kt:424](../app/src/main/java/com/loony/bodokeyboard/BodoIME.kt#L424)). Exclude `TRANSLIT` from auto-cap.
- [ ] **The transliteration buffer isn't reset when the cursor moves.** In `onUpdateSelection`, if `newSelStart != candidatesEnd`, flush or clear the buffer and call `finishComposingText()`. Do the same before `moveCursor`.
- [ ] **`moveCursor` uses the wrong position.** `extracted.selectionStart` is relative to `extracted.startOffset`, so cursor dragging is wrong in long documents. It can also split surrogate pairs ([BodoIME.kt:517-522](../app/src/main/java/com/loony/bodokeyboard/BodoIME.kt#L517-L522)).
- [ ] **Number pad is missing keys.** Add `.`, `-`, `,` for `TYPE_NUMBER_FLAG_DECIMAL` / `SIGNED` fields and `+ * #` for phone fields ([KeyboardScreen.kt:113-120](../app/src/main/java/com/loony/bodokeyboard/KeyboardScreen.kt#L113-L120)). Also handle `TYPE_CLASS_DATETIME`.
- [ ] **Paste can crash.** `primaryClip?.getItemAt(0)` throws on an empty clip. Check `itemCount`, and use `coerceToText()`.
- [ ] **Word delete stops only at spaces.** `BACKSPACE_WORD` ignores newlines as word boundaries.
- [ ] **Enter ignores `IME_FLAG_NO_ENTER_ACTION`.** It should insert a newline when that flag is set.

### Suggestions and learning

- [ ] **Two different apostrophes are used.** The engine outputs `ʼ` (U+02BC), but `bodo_words.txt` and the seed rules use ASCII `'`, so words like `बरʼ` never match `बर'`. Pick one and normalise everywhere ([BodoTranslitMappings.kt:90](../app/src/main/java/com/loony/bodokeyboard/transliteration/BodoTranslitMappings.kt#L90)).
- [ ] **The English word list is never used.** English mode suggests Bodo transliterations, and an empty field always shows three Bodo words. Use `englishWordList` in English mode.
- [ ] **`english_words.txt` has 69 duplicate entries.** Dedupe it.
- [ ] **`bodo_words.txt` is tiny** (162 words). Expand it.
- [ ] **The winning learned rule is random.** `getStableRules` has no `ORDER BY`, so when one Latin word maps to several outputs, which one wins is arbitrary. Order by `usage_count ASC` so the highest count wins ([TransliterationDatabase.kt:204](../app/src/main/java/com/loony/bodokeyboard/transliteration/TransliterationDatabase.kt#L204)).
- [ ] **`getLearnedRules` uses `LIKE` without escaping.** `_` and `%` act as wildcards (and `_` is a transliteration key). Escape them, or use `substr(latin, 1, n) = ?`.
- [ ] **"Clear learned words" doesn't reach the running keyboard.** Settings uses its own view model, so the keyboard's engine keeps the old rules. Refresh the rules from the database in `onStartInputView`, or share one database/engine instance across the process.
- [ ] **Component learning is dead code.** In `learnTransliteration`, every component equals the engine default, so `learn()` returns early every time. Remove it or rework it.
- [ ] **Unused database methods.** `updateRule`, `deleteRule` and `getAllRules` are never called. `updateRule` would also crash on a `UNIQUE` conflict. Either wire them to the "Personal dictionary" screen or delete them.

### GIFs

- [ ] **Search text isn't URL-encoded.** URL-encode the query (`URLEncoder.encode(query, "UTF-8")`) ([KeyboardViewModel.kt:122](../app/src/main/java/com/loony/bodokeyboard/viewmodel/KeyboardViewModel.kt#L122)).
- [ ] **Stale searches overwrite newer results.** Cancelling a search doesn't stop the network request already in progress. After the request, check `isActive` and that `query == lastGifQuery` before writing state, and update state on `Dispatchers.Main`.
- [ ] **Connections aren't closed.** Call `connection.disconnect()` in a `finally` block, in both `searchGifs` and `downloadGif`.
- [ ] **Failed downloads leave a partial file** that is then served forever. Download to a temp file and rename it on success.
- [ ] **The GIF cache is never cleaned up.** Add a size or age limit for `cacheDir/gifs`.
- [ ] **GIF search keyboard is limited.** It has no space key and is lowercase only.

### Emoji

- [ ] **Skin tones are offered on every emoji.** Long-pressing 🍕 creates broken sequences ([EmojiKeyboard.kt:586](../app/src/main/java/com/loony/bodokeyboard/ui/emoji/EmojiKeyboard.kt#L586)). Only offer them for emoji that support skin tones, and handle VS16 (`U+FE0F`) and ZWJ sequences correctly.
- [ ] **Newer emoji show as blank boxes on older devices.** Emoji from Unicode 14–15 (🫨, 🫵, 🫤…) need newer Android than the app's minimum (API 24). Add `androidx.emoji2`, or filter them out by API level.
- [ ] **Search matches too much and runs too often.** It recomputes on every redraw and uses substring matching, so "a" matches almost everything. Wrap it in `remember(searchQuery)` and prefer prefix matching.
- [ ] **Duplicate keyword entries.** Some `EMOJI_KEYWORDS` lists contain the same emoji twice (e.g. "smile"), which inflates search scores.

### "Try It" preview screen ([PreviewScreen.kt](../app/src/main/java/com/loony/bodokeyboard/ui/preview/PreviewScreen.kt))

- [ ] **Toolbar buttons type their command names.** `PASTE`, `COLLAPSE` and `SUGGESTION_TOGGLE` hit the `else` branch and are inserted as literal text.
- [ ] **Choosing a GIF types its `content://` URI** as text.
- [ ] **Suggestions lag one keystroke.** They're computed from the old `text`.
- [ ] **Backspace splits emoji.** It uses `dropLast(1)`. Use a `BreakIterator`, as the keyboard does.
- [ ] **Transliteration replaces the wrong amount of text.** It uses the Latin buffer length instead of the length of the Devanagari already shown.
- [ ] **Bottom padding is doubled.** `navigationBarsPadding()` adds padding inside a `Scaffold` that already pads.

### Settings and setup

- [ ] **Check the `bodokey.app` links.** The privacy and feedback links point to that domain; confirm it exists and serves a real privacy policy (the Play Store requires one for keyboards).
- [ ] **Version is hardcoded.** Read it from `BuildConfig.VERSION_NAME` instead of `"1.0.0"` (the build says `1.0`).

---

## 🟡 Build, release and compliance

- [ ] **Unsigned AAB.** `build-release.sh --aab` produces an unsigned bundle. Fixed by removing the script (item 1); add a `signingConfig` read from env/`.env` if Gradle signing is wanted.
- [ ] **No minification.** Turn on `isMinifyEnabled` and `isShrinkResources` for release. `material-icons-extended` without R8 inflates the APK considerably. Add keep rules for kotlinx-serialization.
- [ ] **Giphy key and attribution.** The `GIPHY_API_KEY` in BuildConfig can be pulled out of the APK; use a restricted key or a proxy. Add the "Powered by GIPHY" credit that Giphy requires.
- [ ] **Backups.** `allowBackup=true` with template rules sends the learned-words database and recent emoji to the cloud. Exclude `transliteration.db`, or disable backup ([backup_rules.xml](../app/src/main/res/xml/backup_rules.xml), [data_extraction_rules.xml](../app/src/main/res/xml/data_extraction_rules.xml)).
- [ ] **Network-access disclosure.** An internet-capable keyboard must disclose in its privacy policy that GIF search queries are sent to Giphy.
- [ ] **Dependencies:**
  - [ ] Move `lifecycle-service` and `kotlinx-serialization-json` into `libs.versions.toml`.
  - [ ] Remove `lifecycle-service` and `appcompat` if they're unused.
  - [ ] Update kotlinx-serialization (1.6.3) and the Compose BOM (2025.02.00) to match Kotlin 2.3 / AGP 9.2.
  - [ ] Remove the unused `[plugins]` aliases from the catalog.
  - [ ] Apply the 6 `GradleDependency` and 5 `NewerVersionAvailable` lint suggestions.
- [ ] **Themes.** `themes.xml` still has the template purple/teal `Theme.MaterialComponents` theme. Switch to a plain `android:Theme.Material.NoActionBar` (lets you drop the `material` dependency).
- [ ] **Tests.** Replace the placeholder tests with unit tests for `TransliterationEngine` (tokenizer, halant insertion, `ng`/`M` rule, the unaspirated `ko`/`to`/`po` rule) and for `KeyboardViewModel.updateEditorInfo`.

---

## ⚪ Minor

- [ ] **Buttons that do nothing:** Mic ([ToolbarRow.kt:107](../app/src/main/java/com/loony/bodokeyboard/ui/keyboard/ToolbarRow.kt#L107)), Stickers, Emoticons, Personal dictionary, Keyboard theme, Open-source licenses. Implement or hide them.
- [ ] **Number hints don't work.** The hints on q–p (1–0) do nothing on long-press. Make long-press type the number, or remove the hints.
- [ ] **Key popup position.** The popup offset is in raw pixels (`IntOffset(0, -110)`). Convert from dp.
- [ ] **Bodo layout:**
  - [ ] Rows 3 and 4 don't line up (`isRow2` is set on the wrong row).
  - [ ] There's no apostrophe key, even though Bodo spelling uses one.
  - [ ] There's no emoji key in the bottom row.
- [ ] **Accessibility.** Some keys have no accessible label: the English space key and the emoji icon key.
- [ ] **Shared Shift state.** The emoji search keyboard shares Shift/Caps state with the main keyboard.
- [ ] **View model is never cleared.** `BodoIME` creates its `KeyboardViewModel` directly, so `store.clear()` never cancels its coroutine scope or closes the database. Get it through `ViewModelProvider(this)`.
- [ ] **Threading.** Several Compose state values are written from `Dispatchers.IO` (GIF loading/error/results). Switch to `Main` before writing.
- [ ] **Two database instances in one process.** The settings/preview screens and the keyboard each open their own SQLiteOpenHelper on the same database. Share one instance.
- [ ] **Seed data needs a native speaker's review.** `w` maps to `ो` in `nwng→नों` but to `ु` in `hwn→हुन` and `gwdan→गुदान`. `labw→लाबों` adds an anusvara not in the input. `zau→जाउ` vs `rao→राव` is inconsistent ([TransliterationDatabase.kt:58-113](../app/src/main/java/com/loony/bodokeyboard/transliteration/TransliterationDatabase.kt#L58-L113)).
- [ ] **Lint warnings:** the round and square launcher icons are duplicates (`IconDuplicates`), the launcher shape is flagged (`IconLauncherShape`), there are 5 unused resources, and 14 `UseKtx` suggestions.
- [ ] **README** should explain how to turn on transliteration once item 2 is fixed, and document the `GIPHY_API_KEY` entry in `local.properties`.
