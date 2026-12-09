WiFi Audio Streaming (Android) - licences and third-party notices
=================================================================

Copyright (c) 2025-2026 Marco Morosi and contributors.

The source code of WiFi Audio Streaming is licensed under the European Union
Public Licence v1.2 (EUPL-1.2): its text is licenses/wifi-audio-streaming/LICENSE.txt
(LICENSE.md of the source repository), and licenses/wifi-audio-streaming/NOTICE.txt
is the notice of the app. Source: https://github.com/marcomorosi06/WiFiAudioStreaming-Android

The app contains the third-party components listed below. Each keeps its own
licence. The full text of every licence named here is inside the app, in the
folder "licenses/" of its assets that holds this file; licenses/files.txt
lists every file of it, and Settings > About > Open-source licences shows
each one. Where each text was copied from (repository, commit, SHA-256) is
pinned in scripts/licence-copies.lock of the source repository, and every
build checks the texts against it. Every library and every native library
of the APK, for every ABI, is recorded with the texts that cover it in
licence-inventory.lock of the source repository; a release build with one
that is not there is refused.

This file describes the APKs published from v2.0.0. Sections: 1 content of
the app not under the EUPL, 2 Java and Kotlin libraries, 3 native libraries,
4 WFAS v3 native module, 5 source code.


1. CONTENT OF THE APP NOT UNDER THE EUPL, AND OTHER CREDITS
-----------------------------------------------------------

Sounds (res/raw/connection_sound.wav, res/raw/disconnection_sound.wav)
  Free sounds, with no restriction: they can be used, changed and
  redistributed, also for a commercial purpose, with no attribution
  required.

Title font (res/font/title_flex.ttf, the page titles of the settings)
  A subset of Google Sans Flex 5.000, Copyright 2015 The Google Sans Flex
  Authors, under the SIL Open Font License 1.1 with no Reserved Font Name:
  google-sans-flex/OFL.txt. It keeps two axes (weight, width), the Latin
  letters and the typographic punctuation, and is renamed "WFAS Title";
  scripts/make-title-font.py of the source repository makes it from the
  font of github.com/google/fonts at the pinned commit. "Google", "Google
  Sans" and "Google Sans Flex" are trademarks of Google LLC
  (google-sans-flex/TRADEMARKS.md); this app is not affiliated with or
  endorsed by Google.

WFAS v2 protocol
  The WiFi Audio Streaming wire protocol is this project's own. Its C
  reference implementation is published separately under the MIT License
  (Copyright (c) 2026 Marco Morosi, https://github.com/marcomorosi06/wfas-protocol)
  and is not part of this app.

WFAS v3 protocol
  The v3 protocol is also this project's own. Its C reference core is part
  of the app, under the MIT License: see section 4.

AAC encoding uses Android's own MediaCodec API: the app bundles no
third-party media codec besides libopus (section 4). It contains no
proprietary dependency and no Google Play Services or ML Kit component.


2. JAVA AND KOTLIN LIBRARIES
----------------------------

Unless noted, under the Apache License 2.0 (licenses/apache-2.0/LICENSE-2.0.txt),
with each project's own copy, and its NOTICE where it has one, in
licenses/<project>/.

  AndroidX and Jetpack Compose - Copyright The Android Open Source Project
    activity 1.9.0, annotation 1.9.1, appcompat 1.1.0, arch core 2.2.0,
    autofill 1.0.0, camera (core, camera2, lifecycle, video, view) 1.4.2,
    collection 1.5.0, compose (BOM 2024.09.00: runtime 1.9.0-beta03; ui
    1.8.2; foundation, animation, material-ripple 1.8.1; material3
    1.5.0-alpha02; material icons core and extended 1.7.0), concurrent
    1.1.0, core 1.17.0, core-remoteviews 1.1.0, core-splashscreen 1.0.1,
    core-viewtree 1.0.0, cursoradapter, customview, datastore 1.0.0,
    drawerlayout, emoji2 1.4.0, exifinterface 1.3.2, fragment 1.1.0, glance
    1.1.0, graphics-path and graphics-shapes 1.0.1, interpolator, lifecycle
    2.9.0, loader, profileinstaller 1.4.1, room 2.2.5, savedstate 1.3.0,
    security-crypto 1.1.0, sqlite 2.1.0, startup 1.1.1, tracing 1.2.0,
    vectordrawable 1.1.0, versionedparcelable 1.1.1, viewpager 1.0.0, work
    2.7.1; their native libraries are in section 3
                                                licenses/apache-2.0/
  Kotlin standard library 2.0.21 (and kotlin-stdlib-jdk7/jdk8 1.9.10)
    Copyright JetBrains s.r.o. and respective authors and developers.
    Contains code derived from GWT (Apache-2.0), Guava (Apache-2.0) and
    Boost (Boost Software License 1.0) ........ licenses/kotlin/
  kotlinx.coroutines 1.8.1 (core, android, jdk8)
    Copyright JetBrains s.r.o. and contributors licenses/kotlinx-coroutines/
  kotlinx.serialization 1.7.3 (core) ........... licenses/kotlinx-serialization/
  Ktor 2.3.11 (ktor-network, ktor-io, ktor-utils)
    Copyright JetBrains s.r.o. ................ licenses/ktor/
  ZXing Core 3.5.3 (pairing QR codes)
    Copyright the ZXing authors ............... licenses/zxing/
  zxing-cpp 2.3.0 (Android wrapper: decoding the QR codes from the camera,
    on the device; its native library is in section 3)
                                                licenses/zxing-cpp/LICENSE
  Tink 1.8.0 (com.google.crypto.tink:tink-android, used by AndroidX
    security-crypto) - Copyright Google LLC .... licenses/tink/
  Gson 2.8.9 (used by Tink) - Copyright Google Inc.
                                                licenses/gson/
  JetBrains Java Annotations 23.0.0 ............ licenses/jetbrains-annotations/
  Guava ListenableFuture 1.0 (Copyright The Guava Authors), AutoValue
    annotations 1.6.3 (Copyright Google LLC), JSpecify 1.0.0 (Copyright
    The JSpecify Authors) ..................... licenses/apache-2.0/
  Bouncy Castle 1.86 (bcprov-jdk18on): Bouncy Castle Licence (MIT)
    Copyright (c) 2000-2026 The Legion of the Bouncy Castle Inc.
                                                licenses/bouncycastle/
  SLF4J API 1.7.36 (used by Ktor): MIT
    Copyright (c) 2004-2022 QOS.ch Sarl ....... licenses/slf4j/


3. NATIVE LIBRARIES (lib/<abi>/ of the APK)
-------------------------------------------

The APK carries the native libraries below for each of its four ABIs:
arm64-v8a, armeabi-v7a, x86 and x86_64.

  libwfas3.so .......................... section 4

  libzxingcpp_android.so (zxing-cpp 2.3.0, from its Android AAR)
    zxing-cpp core and Android wrapper  Apache-2.0      licenses/zxing-cpp/LICENSE
      Copyright the ZXing authors, Nu-book Inc., Axel Waggershauser, Huy
      Cuong Nguyen and contributors.
    libzueci 1.0.1 (ECI character sets, inside zxing-cpp)
                                       BSD-3-Clause    licenses/zxing-cpp/libzueci-BSD-3-Clause.txt
      Copyright (C) 2022 gitlost, adapted from libzint: the notice of its
      source is licenses/zxing-cpp/libzueci-copyright.txt. zxing-cpp carries
      only its SPDX identifier, so the text is SPDX's BSD-3-Clause; in it,
      "<year> <owner>" stands for "2022 gitlost".
    UTF-8 decoder by Bjoern Hoehrmann (inside libzueci)
                                       MIT             licenses/zxing-cpp/libzueci-utf8-decoder-MIT.txt
      Copyright (c) 2008-2009 Bjoern Hoehrmann.
    LLVM libc++ (the C++ runtime of the NDK, linked in statically)
                                       Apache-2.0 WITH LLVM-exception
                                                       licenses/llvm-libcxx/

  libimage_processing_util_jni.so (AndroidX camera-core 1.4.2)
    CameraX image processing ......... Apache-2.0      licenses/apache-2.0/
      Copyright The Android Open Source Project.
    libyuv (YUV conversion, linked in statically, as camera-core says)
                                       BSD-3-Clause, with Google's
                                       additional patent grant
                                                       licenses/libyuv/
      Copyright 2011 The LibYuv Project Authors.

  libsurface_util_jni.so (AndroidX camera-core 1.4.2)
                                       Apache-2.0      licenses/apache-2.0/
  libandroidx.graphics.path.so (AndroidX graphics-path 1.0.1)
                                       Apache-2.0      licenses/apache-2.0/
      Copyright The Android Open Source Project.

  Every library built with the NDK may contain, statically linked, parts of
  its compiler runtime (LLVM compiler-rt builtins and, where the library
  uses the C++ standard library, LLVM libc++): Apache-2.0 WITH
  LLVM-exception, licenses/llvm-libcxx/LICENSE.TXT. The exception allows
  them in compiled programs without the attribution the Apache License
  otherwise asks for; the text is here anyway. The C library and the other
  system libraries they call (bionic, liblog, libandroid, libjnigraphics)
  are part of Android, not of the app.


4. WFAS V3 NATIVE MODULE (libwfas3.so: pairing, handshake, encryption, Opus)
---------------------------------------------------------------------------

The library libwfas3.so is built from the folder app/src/main/cpp/wfas3 of
the source repository, with the NDK and without the C++ runtime
(ANDROID_STL=none). The build checks every file against MANIFEST.sha256
there. Compiled into it:

  WFAS v3 reference core (draft 8) . MIT                licenses/wfas3/
    Copyright (c) 2026 Marco Morosi. wfas.c, wfas_tp.c, wfas_tp_mlkem.c.
    Its NOTICE (licenses/wfas3/NOTICE) lists the components below and
    reproduces their licences in full.
  HACL* (hacl-packages, commit 05c3d8fb321ed65e3db3a6a8b853019e86fb40a2)
    X25519, ChaCha20-Poly1305, SHA-2, HMAC, HKDF, HMAC-DRBG
                                     MIT                licenses/hacl-star/
    Copyright (c) 2016-2022 INRIA, CMU and Microsoft Corporation;
    Copyright (c) 2022-2023 HACL* Contributors; Copyright (c) 2022 Cryspen
    Sarl. Distributed by Cryspen under MIT or Apache-2.0, used under MIT.
  KaRaMeL support headers (with hacl-packages)
                                     Apache-2.0         licenses/hacl-star/LICENSE-APACHE
    Copyright (c) INRIA and Microsoft Corporation.
  libcrux ML-KEM-768 (libcrux_mlkem768_sha3.h, as generated by OpenSSH
    V_10_2_P1 from libcrux 84c5d87b3092c59294345aa269ceefe0eb97cc35)
                                     MIT                licenses/wfas3/NOTICE
    Copyright (c) 2024 Cryspen; parts from Eurydice, Copyright 2024
    Eurydice Contributors and Cryspen Sarl, MIT or Apache-2.0.
  fiat-crypto Curve25519 field arithmetic (commit
    3d2880ef2803faa9385589a81a835d5828eb3d38)
                                     MIT OR Apache-2.0 OR BSD-1-Clause,
                                     used under MIT     licenses/fiat-crypto/
    Copyright (c) 2015-2020 the fiat-crypto authors (licenses/fiat-crypto/AUTHORS).
  libopus 1.5.2 (commit ddbe48383984d56acd9e1ab6a090c54ca6b735a6), a subset
    of its sources: the codec, without tools, tests or DNN models
                                     BSD-3-Clause       licenses/opus/
    Copyright 2001-2023 Xiph.Org, Skype Limited, Octasic, Jean-Marc Valin,
    Timothy B. Terriberry, CSIRO, Gregory Maxwell, Mark Borgerding, Erik de
    Castro Lopo, Mozilla, Amazon. Opus is subject to the royalty-free
    patent licences named in licenses/opus/COPYING.

  The JNI glue of the app (app/src/main/cpp/wfas3/glue) is under the EUPL,
  like the rest of the app.


5. SOURCE CODE
--------------

The source of the app is the repository at the tag of each release; it
includes the complete source of libwfas3.so and of everything section 4
lists (app/src/main/cpp/wfas3). Every release also carries
wifi-audio-streaming-android-v<version>-source.tar.xz, the same source in
one archive. None of the licences in sections 2 and 3 asks for the source of
the libraries the app takes from Google's Maven repository or Maven Central;
their sources are published by their projects.
