import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.cuscus.wifiaudiostreaming"
    compileSdk = 36

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    defaultConfig {
        applicationId = "com.cuscus.wifiaudiostreaming"
        minSdk = 24
        targetSdk = 36
        versionCode = 13
        versionName = "1.3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // libwfas3 (WFAS v3) for every ABI the app runs on.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=none", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            }
        }
    }

    // The NDK used for libwfas3; pinned so that every build compiles the same code.
    ndkVersion = "27.2.12479018"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            // Release flags for libwfas3 (no debug information in the library).
            externalNativeBuild {
                cmake {
                    arguments += "-DCMAKE_BUILD_TYPE=Release"
                }
            }
            isMinifyEnabled = false
            isCrunchPngs = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "META-INF/versions/**"
        }
        jniLibs {
            keepDebugSymbols += "**/*.so"
        }
    }
}

dependencies {

    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.activity.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    // implementation(libs.androidx.material3.jvmstubs)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    implementation("androidx.compose.material:material-icons-extended:1.5.0")
    implementation("androidx.datastore:datastore-preferences:1.0.0")
    implementation("androidx.glance:glance-appwidget:1.1.0")
    implementation("androidx.glance:glance-material3:1.1.0")
    // ViewModel per Compose
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.1")

    // Ktor: only the raw socket layer is used. The client and server modules
    // were never imported and only added code (and known CVEs) to the APK.
    implementation("io.ktor:ktor-network:2.3.11")

    implementation("org.bouncycastle:bcprov-jdk18on:1.86")

    // Coroutine
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.0")

    implementation("androidx.core:core-splashscreen:1.0.1")

    implementation("androidx.graphics:graphics-shapes:1.0.1")

    // ZXing Core (Java): sola generazione dei QR di pairing.
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxingcpp.android)
}

// --- Third-party notices: nothing ships without them --------------------------
// Every library of the release APK and every native library in it must be
// accounted for in app/src/main/res/raw/third_party_licenses.txt:
//   - the modules of releaseRuntimeClasspath must be exactly the ones recorded
//     in scripts/release-dependencies.lock, so that a new or updated
//     dependency cannot reach the APK before its notice is reviewed;
//   - every .so the release APK merges must be named in the notices.
// './gradlew :app:writeReleaseDependencies' records the modules: run it after
// changing a dependency and updating the notices, read the diff and commit it.
// The release workflow runs ':app:checkThirdPartyNotices' before building.

val releaseDependenciesLock = rootProject.file("scripts/release-dependencies.lock")
val thirdPartyNotices = file("src/main/res/raw/third_party_licenses.txt")

/** group:name:version of every module of the release APK, sorted. */
fun releaseModules(): List<String> =
    configurations.getByName("releaseRuntimeClasspath").incoming.resolutionResult.allComponents
        .mapNotNull { it.id as? ModuleComponentIdentifier }
        .map { "${it.group}:${it.module}:${it.version}" }
        .distinct()
        .sorted()

fun readReleaseDependenciesLock(): List<String> =
    if (!releaseDependenciesLock.isFile) emptyList()
    else releaseDependenciesLock.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

val writeReleaseDependencies by tasks.registering {
    group = "verification"
    description = "Records the modules of the release APK in scripts/release-dependencies.lock"
    outputs.upToDateWhen { false }
    doLast {
        val header = if (releaseDependenciesLock.isFile)
            releaseDependenciesLock.readLines().takeWhile { it.startsWith("#") || it.isBlank() }.joinToString("\n").trimEnd()
        else "# Modules of the release APK (see app/build.gradle.kts)."
        val modules = releaseModules()
        releaseDependenciesLock.writeText(header + "\n\n" + modules.joinToString("\n") + "\n")
        logger.lifecycle("[notices] recorded ${modules.size} modules in ${releaseDependenciesLock.path}: read the diff and commit it")
    }
}

val checkThirdPartyNotices by tasks.registering {
    group = "verification"
    description = "Checks that every library and native library of the release APK has its notice"
    dependsOn("mergeReleaseNativeLibs")
    outputs.upToDateWhen { false }
    doLast {
        val problems = mutableListOf<String>()

        val recorded = readReleaseDependenciesLock()
        val resolved = releaseModules()
        if (recorded.isEmpty()) {
            problems += "scripts/release-dependencies.lock records no module yet: review the notices, " +
                "then run './gradlew :app:writeReleaseDependencies' and commit the lock"
        } else {
            (resolved - recorded.toSet()).forEach { problems += "new in the release APK, not reviewed: $it" }
            (recorded - resolved.toSet()).forEach { problems += "recorded, no longer in the release APK: $it" }
        }

        val notices = thirdPartyNotices.readText()
        val nativeLibs = layout.buildDirectory.dir("intermediates/merged_native_libs/release").get().asFile
            .walkTopDown().filter { it.isFile && it.name.endsWith(".so") }.map { it.name }.toSortedSet()
        if (nativeLibs.isEmpty()) problems += "no native library found in the merged release libraries"
        nativeLibs.filterNot { notices.contains(it) }.forEach {
            problems += "$it is in the release APK, but third_party_licenses.txt does not name it"
        }

        if (problems.isNotEmpty()) {
            throw GradleException(
                "The third-party notices do not cover the release APK:\n  " + problems.joinToString("\n  ") +
                    "\nUpdate app/src/main/res/raw/third_party_licenses.txt (and THIRD_PARTY_LICENSES.md), " +
                    "then run './gradlew :app:writeReleaseDependencies'."
            )
        }
        logger.lifecycle("[notices] ${resolved.size} modules as recorded, ${nativeLibs.size} native libraries named: ${nativeLibs.joinToString(", ")}")
    }
}

tasks.named("check") {
    dependsOn(checkThirdPartyNotices)
}
