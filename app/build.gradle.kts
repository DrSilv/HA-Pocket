import java.security.KeyStore

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "de.drsilv.hapocket"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.drsilv.hapocket"
        minSdk = 26
        // Bewusst 28: Ab 29 verbietet Android, Programme aus dem App-Speicher
        // auszuführen. Das Linux (proot) braucht genau das. Termux macht es genauso.
        targetSdk = 28
        // Bau-Nummer + 100: das Repo wurde am 28.11.2026 neu angelegt (Zählung begann wieder bei 1),
        // vorher verteilte Versionen gingen bis 0.1.72. Muss zu version.json im Workflow passen.
        val buildNo = (System.getenv("GITHUB_RUN_NUMBER") ?: "0").toInt() + 100
        versionCode = buildNo
        versionName = "0.1.$buildNo"
        ndk { abiFilters += listOf("arm64-v8a") }
        // Weckwort: kleine native Bibliothek für die Ton-Aufbereitung (Quellen: scripts/fetch-wakeword.sh)
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static") } }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        // Der Signierschlüssel liegt nicht im Repo, sondern in den GitHub-Secrets
        // (HAPOCKET_KEYSTORE_B64 / HAPOCKET_KEYSTORE_PASSWORD) und wird im Bau als Datei
        // bereitgestellt. Ohne ihn (lokaler Bau, Forks) signiert Gradle mit dem üblichen
        // Debug-Schlüssel des Rechners – solche Bauten lassen sich nicht über eine
        // offizielle Version installieren.
        val ksPath = System.getenv("HAPOCKET_KEYSTORE")
        val ksPass = System.getenv("HAPOCKET_KEYSTORE_PASSWORD")
        if (!ksPath.isNullOrEmpty() && !ksPass.isNullOrEmpty()) {
            create("release") {
                val ks = KeyStore.getInstance("PKCS12")
                file(ksPath).inputStream().use { ks.load(it, ksPass.toCharArray()) }
                storeFile = file(ksPath)
                storeType = "pkcs12"
                storePassword = ksPass
                keyAlias = ks.aliases().toList().first { ks.isKeyEntry(it) }
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    packaging {
        // proot muss als echte Datei im lib-Ordner liegen, damit Android es starten darf
        jniLibs.useLegacyPackaging = true
        // Die mitgelieferten Programme (proot, talloc …) NICHT nachbearbeiten: Seit die App einen eigenen
        // nativen Baustein hat, entfernt der Bau sonst „Debug-Symbole“ aus allen lib*.so – proot und sein
        // Lader stürzen danach sofort ab (Code 139). Gefunden am 05.12.2026 mit 0.1.122.
        jniLibs.keepDebugSymbols += "**/*.so"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
        disable += listOf("ExpiredTargetSdkVersion", "OldTargetApi")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("com.github.luben:zstd-jni:1.5.6-10@aar")
    // Weckwort: führt die microWakeWord-Modelle aus
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
    testImplementation("junit:junit:4.13.2")
}
