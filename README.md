<img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="">

# Mushaf

The Quran as printed in Madinah, with its meaning, its recitation and help
to learn it by heart. No account, no tracking, no ads.

<img src="fastlane/metadata/android/en-US/images/demo.webp" width="270" alt="Mushaf filmed on a phone">

## What it does

- The Madinah mushaf page by page, in the King Fahd Complex's own fonts,
  or with the tajweed in colour and its legend; two pages side by side on a
  tablet.
- Hafs or Warsh: the Complex's Warsh mushaf with its own count, script
  and reciters.
- Hold a word for its meaning, its sound on its own, the ayah's
  translation and tafsir, a bookmark, a note, or the recitation from there.
- Read with the meaning: word by word, more than 380 translations in about
  100 languages, ten books of tafsir in English and Arabic.
- Listen to 13 reciters in Hafs and 5 in Warsh: the word recited lights up and the page turns
  with the voice; an ayah or a passage repeated as often as you like; a
  sleep timer, or a stop at the end of the surah.
- Hifz: a new lesson each day and the revision of what you know, spaced
  so that no page is forgotten; similar ayat side by side, where they part
  ways; recite to the phone and each word shows as you say it; continue a
  random ayah from what you know; the words that slipped, to revise first.
- Find an ayah by reciting a few of its words to the phone (heard on the
  phone itself).
- Play: Juz 'Amma for children, six games and three stars a surah, each
  child with their own stars.
- A khatmah in 7 to 60 days: the day's pages, followed as you turn them.
- The days you read and your streak.
- Share an ayah as an image, in the mushaf's script, with its meaning or not.
- Home-screen widgets: a du'a from the Quran each day, the khatmah, reading on.
- Everything can be kept on the phone to read and listen offline.
- In English, Albanian, Arabic, Azerbaijani, Bengali, Bosnian, Dutch, French,
  German, Hindi, Indonesian, Italian, Kabyle, Malay, Persian, Portuguese,
  Russian, Spanish, Swahili, Turkish, Urdu and Uzbek,
  following the phone or chosen in Settings.

## Install

Android 12 or newer. Install and update it with
[Store](https://github.com/213YaZ786/Store), or download the APK from
[Releases](https://github.com/213YaZ786/Mushaf/releases).

## Check the file

Each release gives the file's SHA-512 and SHA-256 and the SHA-256 of the certificate that signed it.

- The file: `sha512sum Mushaf-<version>.apk` must give the release's line.
- The certificate: `apksigner verify --print-certs Mushaf-<version>.apk` must give `8b92df3096399ba496eac3b04cc43516f881165c8f6a7cd832ab5eb1f48179ec`.
- Where it was built: `gh attestation verify Mushaf-<version>.apk -R 213YaZ786/Mushaf`.

## Privacy

What you read, bookmark, learn and recite stays on your phone. Reciting to
the phone is heard on the phone itself and never recorded nor sent. The
app connects only to fetch what you use (page fonts, translations, tafsir,
recitations, the speech model), to check its list of sources once a week
and, unless you turn it off, to check for a new version on GitHub.

## Text and sources

Every ayah of the app is checked letter by letter before each release:
Hafs against the Tanzil Project's text, Warsh and its pages against the
King Fahd Complex's earlier Warsh release. Every page font is checked
against its fingerprint when it is downloaded.

- Quran text and page fonts: King Fahd Glorious Quran Printing Complex,
  through [Quran.com](https://quran.com).
- Text checked against [Tanzil](https://tanzil.net) (CC BY 3.0).
- Warsh text, font and layout: King Fahd Complex (UthmanicWarsh 3.0),
  through [quran-ws/quran-text](https://github.com/quran-ws/quran-text)
  (CC BY 4.0); checked against the Complex's Warsh data v10.
- Warsh recitations with their timing: [mp3quran.net](https://mp3quran.net).
- Translations: [Quran.com](https://quran.com) and
  [fawazahmed0/quran-api](https://github.com/fawazahmed0/quran-api)
  (QuranEnc, Tanzil and others).
- Tafsir, surah introductions and recitations with their timing:
  [Quran.com](https://quran.com) and [quranicaudio.com](https://quranicaudio.com);
  each word's own recording: Quran.com.
- Similar ayat: [Quran Revision Companion](https://github.com/Waqar144/quran_memorization_helper)
  (MIT).
- Speech recognition: [Tarteel](https://huggingface.co/tarteel-ai/whisper-base-ar-quran)'s
  Quran model (Apache-2.0), run by [whisper.cpp](https://github.com/ggml-org/whisper.cpp) (MIT).

## Thanks

MIT. Icons from Google's Material Icons, Apache License 2.0. The themed icon is written in Aref Ruqaa, SIL Open Font License 1.1.
A file of yours that cannot be read is set aside as [Amethyst](https://github.com/vitorpamplona/amethyst) does (MIT).
The widgets fit their texts to their size with code from [AndroidX](https://github.com/androidx/androidx) and Google's [platform-samples](https://github.com/android/platform-samples) (Apache License 2.0).
