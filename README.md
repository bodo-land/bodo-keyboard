# Bodo Keyboard (बर' किब'र्ड)

A modern, fast, and lightweight Android Input Method (IME) for the Bodo language using the Devanagari script.

## 🚀 Features

- **Phonetic Transliteration:** Type Bodo using Roman characters (e.g., typing "aang" results in "आं").
- **Smart Learning:** The keyboard learns your typing style. When you pick a suggestion, it stores the Latin-to-Devanagari mapping in a local database for future accuracy.
- **Compose UI:** A fully modern interface built with Jetpack Compose.
- **Customizable:** 
    - Adjust keyboard height.
    - Toggle haptic feedback and keypress sounds.
    - Multiple modes: Bodo, English, Symbols, and Emojis.
- **In-App Preview:** A "Try It" section in the app to test the keyboard without leaving the application.
- **Setup Guide:** Interactive step-by-step setup to enable and select the keyboard.

## 🛠 Tech Stack

- **Kotlin:** 100% Kotlin codebase.
- **Jetpack Compose:** For the entire keyboard UI and the companion app.
- **SQLite:** To store user-learned transliteration rules.
- **InputMethodService:** The core Android API for custom keyboards.

## ⌨️ How to Use Transliteration

**Turning it on:** tap the **aअ** button in the keyboard's toolbar. It stays highlighted while transliteration is on; tap it again to go back to English. Letters you type appear as Devanagari straight away (underlined until you finish the word), and the suggestion strip offers alternatives. Password fields always use the English layout.

The transliteration engine follows standard phonetic rules for Bodo:
- **Consonants:** `k` -> `ख`, `ko` -> `क`, `g` -> `ग`, `NG` -> `ङ`, etc.
- **Vowels:** `a` -> `आ`, `i` -> `इ`, `w` -> `ओ`, `o` -> inherent vowel/`अ`.
- **Capitals are different letters:** `I` -> `य`, `O` -> `व`, so auto-capitalize is off in this mode.
- **Special:** `ng` gives an anusvara (`thang` -> `थां`); before a vowel it adds `ग` (`thanga` -> `थांगा`). `_` separates two vowels (`a_i` -> `आइ`).
- **Learning:** picking a suggestion teaches the keyboard; after three picks your choice becomes the default for that word. Turn this off with Settings → Learn new words.

## 📥 Installation & Setup

1. **Build the APK:** Open the project in Android Studio and run `app`
   (or `./scripts/install-dev.sh` to build and install a debug build over USB).
2. **Enable Keyboard:** Open the Bodo Keyboard app and follow **Step 1** to enable "Bodo Keyboard" in System Settings.
3. **Select Keyboard:** Follow **Step 2** to select "Bodo Keyboard" as your active input method.
4. **Start Typing:** Open any app (WhatsApp, Notes, etc.) and start typing in Bodo!

## 🔧 Configuration

### GIF search (Giphy API key)

GIF search needs a Giphy API key. Get one from the
[Giphy developer dashboard](https://developers.giphy.com/dashboard/) and add it
to `local.properties` in the project root (this file is gitignored):

```properties
GIPHY_API_KEY=your-key-here
```

Without a key the app still builds, but the GIF panel shows "Couldn't load GIFs".

### Release signing

Release builds are signed with `app/bodokeyboard-release.keystore`. Its password
lives in `.env` in the project root; both files are gitignored and must never
be committed. Copy `.env.example` to `.env` and fill it in, then run:

```bash
./scripts/install-prod.sh        # build, sign and install on a USB device
./build-release.sh --no-install  # build and sign only
```

Keep a safe backup of the keystore and `.env`: without them you can't ship
updates to installed copies of the app.

## 🤝 Contributing

Feel free to fork this project and submit pull requests for any features or bug fixes. For major changes, please open an issue first to discuss what you would like to change.

---
Developed with ❤️ for the Bodo Community.
