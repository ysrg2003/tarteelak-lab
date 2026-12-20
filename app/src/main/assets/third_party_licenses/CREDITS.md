# Credits | الشكر والمصادر

## Quran data | بيانات القرآن
Quran data provided by Quran Foundation (https://quran.foundation, API https://api.quran.com).
Fetched at run time from the Quran Foundation API and audio hosts: ayah audio, word-by-word audio, word timing, tafsir texts and mushaf page layout. Used under the Quran Foundation Developer Terms (https://api-docs.quran.foundation/legal/developer-terms/). The Quran text is shown unmodified.

## Reciters | القراء
Recitations are streamed or downloaded from Quran Foundation audio hosts, except Husary (Murattal and Muallim) and al-Tablawi, which come from mirrors.quranicaudio.com. Reciters offered:
Mahmoud Khalil Al-Husary (Murattal and Muallim), Mishari Rashid al-Afasy, Abdur-Rahman as-Sudais, Saud ash-Shuraym, Abu Bakr al-Shatri, Hani ar-Rifai, Mohamed al-Tablawi, AbdulBaset AbdulSamad (Murattal and Mujawwad), Mohamed Siddiq al-Minshawi (Murattal and Mujawwad).
Downloaded audio stays in the app's private storage and is removed when you delete it.

## Husary word timings | توقيت كلمات الحصري
The app bundles no word-timing file. Husary's word timings are Quran Foundation's own segments for recitation 6, read at run time from the content host (one file per surah) and from the Quran Foundation API as the fallback, the same path as every other reciter. The Husary ayah audio the app plays is streamed or downloaded from https://mirrors.quranicaudio.com/everyayah/Husary_64kbps/, which is the audio those segments describe.

History: a timing file derived from the Quranic Universal Library (QUL, https://qul.tarteel.ai, resource 112, recitation id 20) was bundled from approved-010, removed in v11, restored in v17, and removed again in copy 19 on the owner's decision of 5 December 2026, because QUL states no licence for it and it was measured on a different audio file set. Word clips and highlighting for Husary are unaffected: word clips use Quran Foundation's word-by-word audio, and the windows now come from Quran Foundation's segments for the same recording.

## Word timing data in the pronunciation reference (quran-align) | توقيتات الكلمات في مرجع النطق

`app/src/main/assets/quran/pronunciation_reference.json` carries per-word timings from quran-align by Collin Fair,
https://github.com/cpfair/quran-align, licensed CC BY 4.0, https://creativecommons.org/licenses/by/4.0/.

Changes made: quran-align's segments are mapped onto this app's word tokens, and six ayahs are reconciled explicitly -
2:181, 8:6, 13:37, 15:7, 27:20 and 36:22 - because a word splits or merges across their segments. The alignment is
machine-generated, not human-reviewed. These timings are not from the QUL Husary recording and are not described as
reviewed. No quran-align code is included in the app, only its timing data.

The author asks to be told when the data is used. That is a courtesy request in the project's README, not a condition of
the licence.

## Tafsir | التفاسير
Provided through the Quran Foundation API, by book and author:
No tafsir text is bundled in the app. When the app's own content host is configured, tafsir and the page layout are downloaded from it; it is built from Quran Foundation Content Sync and re-synced every 3 days, inside the 7-day limit the Developer Terms set. Tafsir is requested from the Quran Foundation API and kept on the device. Copies older than 7 days are refreshed from the API in the background; if the refresh fails, the old copy stays until it succeeds. The downloaded Quran Foundation page layout follows the same rule.
- التفسير الميسر (At-Tafsir al-Muyassar), King Fahd Glorious Quran Printing Complex
- الجامع لأحكام القرآن (Al-Jami li-Ahkam al-Quran), al-Qurtubi
- معالم التنزيل (Ma'alim at-Tanzil), al-Baghawi
- التفسير الوسيط (At-Tafsir al-Wasit), Muhammad Sayyid Tantawi
- تفسير القرآن العظيم (Tafsir al-Quran al-Azim), Ibn Kathir

## Quran text and font | النص والخط
The Quran text follows the Madinah Mushaf data of the King Fahd Glorious Quran Printing Complex (KFGQPC). The font "KFGQPC HAFS Uthmanic Script" (version 2.0) is copyright 2010 King Fahd Glorious Quran Printing Complex, AlMadinah AlMunawarrah. It is used unmodified. The license text carried inside the font file allows free use, copying and distribution, and says the font may not be sold, modified, altered, translated, reverse engineered or reproduced, and that KFGQPC keeps full title and ownership.

Status: the KFGQPC font and the text, layout and pronunciation reference files prepared from KFGQPC Madinah Mushaf data are used unmodified. No written permission from KFGQPC has been obtained.

## Speech matching forms | صيغ مطابقة النطق
When you recite, the app compares what the speech recognizer heard with the Quran word on screen. Speech-to-text writes some words the ordinary way (ذلك instead of ذٰلك, يا أيها as two words), so the app needs that ordinary written spelling to avoid marking a correct recitation wrong. It is used only for that comparison, it is never displayed, and it changes nothing else: not the Quran text, not the layout, not the audio, not the scoring.

Where it comes from: the plain (imlaei) spelling of the Quran, obtained from Quran Foundation through Content Sync by this app's own content server and fetched by the app as it needs it. The app keeps a copy on the device and refreshes it at least every 7 days. It is Quran Foundation content under the Developer Terms, used inside the app for comparison only. The rule that joins a standalone vocative or attention particle (يا، ويا، فيا، ها، وها، فها، أيا، أيها) to the word after it is this app's own rule and lives in the app's code. No table of merged forms is bundled in the app or published to the server.

Quran data provided by Quran Foundation.

## Metadata | بيانات التنظيم
Surah, juz and page structure data from the Tanzil Project: source https://tanzil.net , terms of use https://tanzil.net/download , Creative Commons Attribution 3.0 (full text: LICENSE-CC-BY-3.0.txt). The file is used verbatim and unmodified.

## Speech recognition | التعرف على التلاوة
The app defaults to **Quran Lab TajweedFormer V4** (`ai.quranlab:tajweedformer:4.1.2` and `ai.quranlab:tajweedformer-compose:4.1.2`), an on-device Quranic speech model licensed under the **Quran-Lab No-Profit License 1.3 (NPL-1.3)** (https://quranlab.ai/models). The encrypted model (~55.5 MB) is downloaded once on first use by the SDK and runs offline on the device under a signed lease. Core features powered by the model remain free and never paywalled; automatic feedback may contain mistakes and is not an authoritative religious ruling. Anonymous usage/diagnostic counts are sent by the SDK; optional recitation audio sharing is off by default and controlled by the learner via the SDK's consent sheet and settings.

As an alternative/fallback, users can switch in Settings to the Android system speech recognizer (`SpeechRecognizer`), whose installed provider processes the audio and may need Internet. No speech model weights are bundled inside the APK.

## App icon | الأيقونة
Designed by the app owner with an AI tool. The icon is not restricted to this app: it may be changed and reused. Like the app and the whole repository, it is given as sadaqah jariyah (ongoing charity). This is about the icon only; Quran content, fonts and recordings stay under their owners' terms.

## Libraries | المكتبات
All libraries packaged in the app are licensed under the Apache License 2.0 (full text: LICENSE-APACHE-2.0.txt). Checked from the libraries' own published metadata (POM files) on 2026-12-01:
- androidx.activity:activity 1.10.0
- androidx.activity:activity-compose 1.10.0
- androidx.activity:activity-ktx 1.10.0
- androidx.annotation:annotation 1.8.1
- androidx.annotation:annotation-experimental 1.4.1
- androidx.annotation:annotation-jvm 1.8.1
- androidx.arch.core:core-common 2.2.0
- androidx.arch.core:core-runtime 2.2.0
- androidx.autofill:autofill 1.0.0
- androidx.collection:collection 1.4.4
- androidx.collection:collection-jvm 1.4.4
- androidx.collection:collection-ktx 1.4.4
- androidx.compose.animation:animation 1.7.6
- androidx.compose.animation:animation-android 1.7.6
- androidx.compose.animation:animation-core 1.7.6
- androidx.compose.animation:animation-core-android 1.7.6
- androidx.compose.foundation:foundation 1.7.6
- androidx.compose.foundation:foundation-android 1.7.6
- androidx.compose.foundation:foundation-layout 1.7.6
- androidx.compose.foundation:foundation-layout-android 1.7.6
- androidx.compose.material3:material3 1.3.1
- androidx.compose.material3:material3-android 1.3.1
- androidx.compose.material:material-icons-core 1.7.6
- androidx.compose.material:material-icons-core-android 1.7.6
- androidx.compose.material:material-icons-extended 1.7.6
- androidx.compose.material:material-icons-extended-android 1.7.6
- androidx.compose.material:material-ripple 1.7.6
- androidx.compose.material:material-ripple-android 1.7.6
- androidx.compose.runtime:runtime 1.7.6
- androidx.compose.runtime:runtime-android 1.7.6
- androidx.compose.runtime:runtime-saveable 1.7.6
- androidx.compose.runtime:runtime-saveable-android 1.7.6
- androidx.compose.ui:ui 1.7.6
- androidx.compose.ui:ui-android 1.7.6
- androidx.compose.ui:ui-geometry 1.7.6
- androidx.compose.ui:ui-geometry-android 1.7.6
- androidx.compose.ui:ui-graphics 1.7.6
- androidx.compose.ui:ui-graphics-android 1.7.6
- androidx.compose.ui:ui-text 1.7.6
- androidx.compose.ui:ui-text-android 1.7.6
- androidx.compose.ui:ui-tooling-preview 1.7.6
- androidx.compose.ui:ui-tooling-preview-android 1.7.6
- androidx.compose.ui:ui-unit 1.7.6
- androidx.compose.ui:ui-unit-android 1.7.6
- androidx.compose.ui:ui-util 1.7.6
- androidx.compose.ui:ui-util-android 1.7.6
- androidx.compose:compose-bom 2024.12.01
- androidx.concurrent:concurrent-futures 1.1.0
- androidx.core:core 1.15.0
- androidx.core:core-ktx 1.15.0
- androidx.customview:customview-poolingcontainer 1.0.0
- androidx.datastore:datastore 1.1.1
- androidx.datastore:datastore-android 1.1.1
- androidx.datastore:datastore-core 1.1.1
- androidx.datastore:datastore-core-android 1.1.1
- androidx.datastore:datastore-core-okio 1.1.1
- androidx.datastore:datastore-core-okio-jvm 1.1.1
- androidx.datastore:datastore-preferences 1.1.1
- androidx.datastore:datastore-preferences-android 1.1.1
- androidx.datastore:datastore-preferences-core 1.1.1
- androidx.datastore:datastore-preferences-core-jvm 1.1.1
- androidx.emoji2:emoji2 1.3.0
- androidx.graphics:graphics-path 1.0.1
- androidx.interpolator:interpolator 1.0.0
- androidx.lifecycle:lifecycle-common 2.8.7
- androidx.lifecycle:lifecycle-common-java8 2.8.7
- androidx.lifecycle:lifecycle-common-jvm 2.8.7
- androidx.lifecycle:lifecycle-livedata-core 2.8.7
- androidx.lifecycle:lifecycle-process 2.8.7
- androidx.lifecycle:lifecycle-runtime 2.8.7
- androidx.lifecycle:lifecycle-runtime-android 2.8.7
- androidx.lifecycle:lifecycle-runtime-compose 2.8.7
- androidx.lifecycle:lifecycle-runtime-compose-android 2.8.7
- androidx.lifecycle:lifecycle-runtime-ktx 2.8.7
- androidx.lifecycle:lifecycle-runtime-ktx-android 2.8.7
- androidx.lifecycle:lifecycle-viewmodel 2.8.7
- androidx.lifecycle:lifecycle-viewmodel-android 2.8.7
- androidx.lifecycle:lifecycle-viewmodel-ktx 2.8.7
- androidx.lifecycle:lifecycle-viewmodel-savedstate 2.8.7
- androidx.profileinstaller:profileinstaller 1.4.0
- androidx.savedstate:savedstate 1.2.1
- androidx.savedstate:savedstate-ktx 1.2.1
- androidx.startup:startup-runtime 1.1.1
- androidx.tracing:tracing 1.2.0
- androidx.versionedparcelable:versionedparcelable 1.1.1
- com.google.guava:listenablefuture 1.0
- com.squareup.okio:okio 3.4.0
- com.squareup.okio:okio-jvm 3.4.0
- org.jetbrains.kotlin:kotlin-android-extensions-runtime 1.9.22
- org.jetbrains.kotlin:kotlin-parcelize-runtime 1.9.22
- org.jetbrains.kotlin:kotlin-stdlib 2.0.21
- org.jetbrains.kotlin:kotlin-stdlib-common 2.0.21
- org.jetbrains.kotlin:kotlin-stdlib-jdk7 1.8.20
- org.jetbrains.kotlin:kotlin-stdlib-jdk8 1.8.20
- org.jetbrains.kotlinx:kotlinx-coroutines-android 1.7.3
- org.jetbrains.kotlinx:kotlinx-coroutines-bom 1.7.3
- org.jetbrains.kotlinx:kotlinx-coroutines-core 1.7.3
- org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm 1.7.3
- org.jetbrains:annotations 23.0.0
