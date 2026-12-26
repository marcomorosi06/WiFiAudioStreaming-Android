import com.android.build.api.artifact.SingleArtifact
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import java.security.MessageDigest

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
        versionName = "2.0.0"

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
            // R8 (deterministic, so the APK stays reproducible) and resource
            // shrinking: without them the APK carried the whole of BouncyCastle,
            // material-icons-extended and Compose (about 64 MB of dex in 1.2.x).
            // Keep rules: proguard-rules.pro. A stack trace from a release is
            // read with the mapping.txt of a rebuild of its tag (BUILDING.md).
            isMinifyEnabled = true
            isShrinkResources = true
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
            // Data files of BouncyCastle parts the app does not use (Picnic, the
            // X.509 path reviewer); the app uses only ChaCha20-Poly1305, HKDF
            // and SHA-256, which need none. R8 removes their classes anyway.
            excludes += "org/bouncycastle/pqc/**"
            excludes += "org/bouncycastle/x509/**"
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

// --- Licences: nothing ships without them -----------------------------------
// Every licence text copied from another project is pinned in
// scripts/licence-copies.lock (commit and SHA-256 of the text, line endings
// made LF); verifyLicenceCopies checks the copies on every build, and that
// every file of app/src/main/assets/licenses is listed in files.txt and named
// in README.txt. scripts/check-licence-copies.py does the same and, with
// --online, reads each text upstream again (the release workflow runs it).

abstract class VerifyLicenceCopies : DefaultTask() {
    @get:InputFile
    abstract val lock: RegularFileProperty

    @get:InputDirectory
    abstract val folder: DirectoryProperty

    @get:Internal
    abstract val root: DirectoryProperty

    @TaskAction
    fun verify() {
        val base = folder.get().asFile
        val top = root.get().asFile
        fun lfSha(b: ByteArray): String {
            val t = String(b, Charsets.ISO_8859_1).replace("\r\n", "\n").replace("\r", "\n")
            return MessageDigest.getInstance("SHA-256").digest(t.toByteArray(Charsets.ISO_8859_1))
                .joinToString("") { x: Byte -> "%02x".format(x) }
        }
        val problems = mutableListOf<String>()
        val locked = mutableSetOf<String>()
        val pending = mutableListOf<String>()
        lock.get().asFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            val f = line.split(Regex("\\s+"))
            if (f.size != 6) {
                problems += "licence-copies.lock: a line needs 6 fields: $line"
                return@forEach
            }
            val rel = f[5].substringAfter("assets/licenses/")
            locked += rel
            if (f[2] == "-" || f[4] == "-") {
                pending += f[0]
                return@forEach
            }
            val copy = File(base, rel)
            if (!copy.isFile) problems += "${f[0]}: licenses/$rel is missing"
            else if (lfSha(copy.readBytes()) != f[4]) problems += "${f[0]}: licenses/$rel is not the upstream ${f[3]} the lock pins"
        }
        // The app's own licence and the WFAS v3 module's texts: copies of
        // files of this repository (the module itself is only read).
        val own = mapOf(
            "wifi-audio-streaming/LICENSE.txt" to "LICENSE.md",
            "wfas3/LICENSE" to "app/src/main/cpp/wfas3/core/LICENSE",
            "wfas3/NOTICE" to "app/src/main/cpp/wfas3/core/NOTICE"
        )
        for ((rel, original) in own) {
            val a = File(base, rel)
            val b = File(top, original)
            if (!a.isFile || !b.isFile || lfSha(a.readBytes()) != lfSha(b.readBytes())) problems += "licenses/$rel is not $original"
        }
        val written = setOf("README.txt", "files.txt", "wifi-audio-streaming/NOTICE.txt")
        val onDisk = base.walkTopDown().filter { it.isFile }.map { it.relativeTo(base).invariantSeparatorsPath }.toSet()
        val listed = File(base, "files.txt").readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        val readme = File(base, "README.txt").readText()
        // A file is named in README.txt by its path or by the path of a folder that holds it.
        fun named(rel: String): Boolean {
            if (readme.contains(rel)) return true
            val parts = rel.split('/').dropLast(1)
            return (1..parts.size).any { readme.contains(parts.take(it).joinToString("/") + "/") }
        }
        (onDisk - listed).forEach { problems += "licenses/$it is not in licenses/files.txt" }
        (listed - onDisk).forEach { problems += "licenses/files.txt lists $it, which is not there" }
        onDisk.filter { it !in setOf("README.txt", "files.txt") && !named(it) }.forEach { problems += "licenses/$it is not named in licenses/README.txt" }
        onDisk.filter { it !in locked && it !in own && it !in written }.forEach { problems += "licenses/$it is neither pinned nor one of the app's own files" }
        if (pending.isNotEmpty()) {
            logger.warn("Licence texts not pinned yet (a release is refused until they are): $pending. " +
                "Run scripts/check-licence-copies.py --fetch NAME --commit COMMIT.")
        }
        if (problems.isNotEmpty()) throw GradleException("Licence texts:\n  " + problems.joinToString("\n  "))
    }
}

val verifyLicenceCopies by tasks.registering(VerifyLicenceCopies::class) {
    group = "verification"
    description = "Check the licence texts of the app against scripts/licence-copies.lock, README.txt and files.txt"
    lock.set(rootProject.file("scripts/licence-copies.lock"))
    folder.set(file("src/main/assets/licenses"))
    root.set(rootProject.layout.projectDirectory)
}

// The licence inventory, licence-inventory.lock (root of the repository): every
// library of the release APK (releaseRuntimeClasspath, with its exact version)
// and every native library of it, for each ABI (lib/<abi>/<name>.so, as
// mergeReleaseNativeLibs puts them in the APK), each with the licence texts in
// app/src/main/assets/licenses that cover it. The release APK is not packaged
// when it would carry something the inventory does not name, names with
// UNKNOWN or with a text that is not there, or when the inventory names
// something the APK no longer carries.
// -PwriteLicenceInventory=true rewrites it from the APK: it keeps the texts of
// what is already there, guesses those of what is new (UNKNOWN where no rule
// fits) and drops what is gone. Read it, fix every UNKNOWN, commit it.
abstract class LicenceInventory : DefaultTask() {
    @get:Internal
    abstract val inventory: RegularFileProperty

    @get:Internal
    abstract val licences: DirectoryProperty

    @get:Internal
    abstract val nativeLibs: DirectoryProperty

    @get:Input
    abstract val write: Property<Boolean>

    @get:Internal
    abstract val modules: ListProperty<String>

    @TaskAction
    fun run() {
        val apache = "apache-2.0/LICENSE-2.0.txt"
        val llvm = "llvm-libcxx/LICENSE.TXT"
        val guesses = listOf(
            Regex("^org\\.jetbrains\\.kotlinx:kotlinx-coroutines") to "kotlinx-coroutines/LICENSE.txt,kotlinx-coroutines/NOTICE.txt",
            Regex("^org\\.jetbrains\\.kotlinx:kotlinx-serialization") to "kotlinx-serialization/LICENSE.txt",
            Regex("^org\\.jetbrains\\.kotlin:") to "$apache,kotlin/NOTICE.txt,kotlin/boost_LICENSE.txt,kotlin/guava_license.txt,kotlin/gwt_license.txt",
            Regex("^org\\.jetbrains:annotations:") to "jetbrains-annotations/LICENSE.txt",
            Regex("^io\\.ktor:") to "ktor/LICENSE",
            Regex("^com\\.google\\.zxing:") to "zxing/LICENSE,zxing/NOTICE",
            Regex("^io\\.github\\.zxing-cpp:") to "zxing-cpp/LICENSE",
            Regex("^com\\.google\\.crypto\\.tink:") to "tink/LICENSE",
            Regex("^com\\.google\\.code\\.gson:") to "gson/LICENSE",
            Regex("^org\\.bouncycastle:") to "bouncycastle/LICENSE.html",
            Regex("^org\\.slf4j:") to "slf4j/LICENSE.txt",
            Regex("^(androidx|com\\.google\\.guava|com\\.google\\.auto\\.value|org\\.jspecify)[.:]") to apache,
            Regex("^lib/[^/]+/libwfas3\\.so$") to "wifi-audio-streaming/LICENSE.txt,wfas3/LICENSE,wfas3/NOTICE," +
                "hacl-star/LICENSE-MIT,hacl-star/LICENSE-APACHE,fiat-crypto/LICENSE-MIT,fiat-crypto/AUTHORS,opus/COPYING,opus/AUTHORS",
            Regex("^lib/[^/]+/libzxingcpp_android\\.so$") to "zxing-cpp/LICENSE,zxing-cpp/libzueci-BSD-3-Clause.txt," +
                "zxing-cpp/libzueci-copyright.txt,zxing-cpp/libzueci-utf8-decoder-MIT.txt,$llvm",
            Regex("^lib/[^/]+/libimage_processing_util_jni\\.so$") to "$apache,libyuv/LICENSE,libyuv/PATENTS,$llvm",
            Regex("^lib/[^/]+/(libsurface_util_jni|libandroidx\\.graphics\\.path)\\.so$") to "$apache,$llvm",
        )
        val lockFile = inventory.get().asFile
        val known = linkedMapOf<String, String>()
        if (lockFile.isFile) {
            lockFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach {
                val parts = it.split(Regex("\\s+"), limit = 2)
                known[parts[0]] = parts.getOrElse(1) { "UNKNOWN" }
            }
        }
        val libDir = nativeLibs.get().asFile
        val natives = libDir.walkTopDown().filter { it.isFile && it.name.endsWith(".so") }
            .map { "lib/" + it.parentFile.name + "/" + it.name }.distinct().sorted().toList()
        if (natives.isEmpty()) throw GradleException("No native library found in $libDir: run mergeReleaseNativeLibs first")
        val current = modules.get() + natives
        if (write.get()) {
            val kept = current.associateWith { id -> known[id] ?: guesses.firstOrNull { it.first.containsMatchIn(id) }?.second ?: "UNKNOWN" }
            lockFile.writeText(
                "# The licence inventory of the release APK (app/build.gradle.kts, checkLicenceInventory):\n" +
                    "# each library of releaseRuntimeClasspath and each native library of the APK\n" +
                    "# (lib/<abi>/<name>.so), with the texts in app/src/main/assets/licenses that\n" +
                    "# cover it. Made with -PwriteLicenceInventory=true, read and corrected by hand:\n" +
                    "# no line may say UNKNOWN.\n" +
                    kept.entries.sortedBy { it.key }.joinToString("") { "${it.key} ${it.value}\n" }
            )
            val unknown = kept.filterValues { it == "UNKNOWN" }.keys
            logger.lifecycle("Wrote ${lockFile.name} (${modules.get().size} libraries, ${natives.size} native libraries): " +
                "read it" + (if (unknown.isEmpty()) "" else ", fix the UNKNOWN of $unknown") + ", then commit it.")
            return
        }
        if (!lockFile.isFile) {
            throw GradleException("licence-inventory.lock is missing: make it with -PwriteLicenceInventory=true, read it and commit it")
        }
        val problems = mutableListOf<String>()
        val base = licences.get().asFile
        for (id in current) {
            val lic = known[id]
            when {
                lic == null -> problems += "$id is not in licence-inventory.lock"
                lic == "UNKNOWN" -> problems += "$id has no licence in licence-inventory.lock"
                else -> lic.split(',').map { it.trim() }.filter { !File(base, it).isFile }
                    .forEach { problems += "$id: licenses/$it is missing" }
            }
        }
        (known.keys - current.toSet()).forEach { problems += "$it is in licence-inventory.lock, but no longer in the release APK" }
        if (problems.isNotEmpty()) {
            throw GradleException("Licence inventory:\n  " + problems.joinToString("\n  ") +
                "\nRun ./gradlew :app:checkLicenceInventory -PwriteLicenceInventory=true, read the result, " +
                "add the texts of what is new (app/src/main/assets/licenses, scripts/licence-copies.lock, " +
                "files.txt, README.txt, Licenses.kt) and commit.")
        }
        logger.lifecycle("Licence inventory: ${modules.get().size} libraries and ${natives.size} native libraries, each covered.")
    }
}

val checkLicenceInventory by tasks.registering(LicenceInventory::class) {
    group = "verification"
    description = "Check every library and native library of the release APK against licence-inventory.lock " +
        "(-PwriteLicenceInventory=true to rewrite it)"
    dependsOn(verifyLicenceCopies, "mergeReleaseNativeLibs")
    inventory.set(rootProject.file("licence-inventory.lock"))
    licences.set(file("src/main/assets/licenses"))
    nativeLibs.set(layout.buildDirectory.dir("intermediates/merged_native_libs/release"))
    write.set((findProperty("writeLicenceInventory") as String?)?.toBoolean() == true)
    outputs.upToDateWhen { false }
    modules.set(provider {
        configurations.getByName("releaseRuntimeClasspath").incoming.resolutionResult.allComponents
            .filter { it.id is ModuleComponentIdentifier }
            .mapNotNull { it.moduleVersion }
            .map { "${it.group}:${it.name}:${it.version}" }
            .distinct().sorted()
    })
}

tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyLicenceCopies) }
// The release APK is packaged only after its inventory is checked.
tasks.matching { it.name == "packageRelease" }.configureEach { dependsOn(checkLicenceInventory) }
tasks.named("check") { dependsOn(checkLicenceInventory) }

// --- Permissions the app must never have ------------------------------------
// The manifests of the libraries are merged into the app's: a dependency could
// add a permission without a word. This check reads the merged manifest of
// every variant and stops the build if one of these shows up. The permissions
// the app does ask for are in AndroidManifest.xml and in Privacy_Policy.md.
abstract class VerifyPermissions : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @TaskAction
    fun verify() {
        val manifest = mergedManifest.get().asFile.readText()
        val found = FORBIDDEN.filter { manifest.contains("\"android.permission.$it\"") }
        if (found.isNotEmpty()) {
            throw GradleException(
                "The merged manifest asks for permissions the app must not have: $found.\n" +
                    "Remove them in app/src/main/AndroidManifest.xml with tools:node=\"remove\", " +
                    "or drop the dependency that declares them."
            )
        }
    }

    companion object {
        val FORBIDDEN = listOf(
            // Location: Privacy_Policy.md says the app does not ask for it.
            "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION",
            "NEARBY_WIFI_DEVICES", "ACCESS_MEDIA_LOCATION",
            // Files and media.
            "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE",
            "READ_MEDIA_AUDIO", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_VISUAL_USER_SELECTED",
            // People, phone and messages.
            "READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS", "READ_CALENDAR", "WRITE_CALENDAR",
            "READ_PHONE_STATE", "READ_PHONE_NUMBERS", "CALL_PHONE", "READ_CALL_LOG",
            "READ_SMS", "RECEIVE_SMS", "SEND_SMS", "BODY_SENSORS", "ACTIVITY_RECOGNITION",
            // Other apps.
            "QUERY_ALL_PACKAGES", "REQUEST_INSTALL_PACKAGES", "SYSTEM_ALERT_WINDOW", "PACKAGE_USAGE_STATS"
        )
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val verify = tasks.register<VerifyPermissions>("verify${name}Permissions") {
            group = "verification"
            description = "Fails if the merged ${variant.name} manifest asks for a permission the app must not have"
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
        }
        tasks.matching { it.name == "assemble$name" || it.name == "bundle$name" }
            .configureEach { dependsOn(verify) }
    }
}
