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

---

## 🟠 Functional bugs

### Suggestions and learning

- [ ] **`bodo_words.txt` is tiny** (162 words). Expand it.

### Settings and setup

- [ ] **Check the `bodokey.app` links.** The privacy and feedback links point to that domain; confirm it exists and serves a real privacy policy (the Play Store requires one for keyboards).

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
- [ ] **Tests.** `TransliterationEngine` now has unit tests. Still missing: `KeyboardViewModel.updateEditorInfo` (email/password/no-suggestion detection), which needs Robolectric because `EditorInfo` is an Android class.

---

## ⚪ Minor

- [ ] **Seed data needs a native speaker's review.** `w` maps to `ो` in `nwng→नों` but to `ु` in `hwn→हुन` and `gwdan→गुदान`. `labw→लाबों` adds an anusvara not in the input. `zau→जाउ` vs `rao→राव` is inconsistent ([TransliterationDatabase.kt](../app/src/main/java/com/loony/bodokeyboard/transliteration/TransliterationDatabase.kt), `seedInitialRules`).
- [ ] **Next-word suggestions** aren't implemented; their Settings switch is hidden until they are. The old `next_word_suggestions` setting is no longer read anywhere.
