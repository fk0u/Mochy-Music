// macOS Desktop (Intel/AMD x86_64 + Apple Silicon arm64) module for Mochy Music
// (https://github.com/realidkroo/Mochy-Music), GPL-3.0.
// Built on the work of Mochy Music, ViviMusic, Metrolist, InnerTube, and LRCLIB.

import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("kotlin")
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":providers:innertube"))
    implementation(project(":providers:lrclib"))
    implementation(project(":providers:youlyplus"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(libs.innertubex)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.json)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    testImplementation(libs.junit)
}

compose.desktop {
    application {
        mainClass = "com.mochyy.mochymusic.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Mochy Music"
            packageVersion = "1.0.0"
            description = "Lightweight macOS & Windows Music Player based on Mochy Music (GPL-3.0)"
            vendor = "Mochy Music Contributors"

            // Required JRE modules for LocalAudioProxy (jdk.httpserver), HTTPS/TLS (jdk.crypto.ec), and Ktor/OkHttp
            modules(
                "java.instrument",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.sql",
                "jdk.crypto.ec",
                "jdk.httpserver",
                "jdk.unsupported",
            )

            macOS {
                bundleID = "com.mochyy.mochymusic.desktop"
                dockName = "Mochy Music"
                iconFile.set(project.file("src/main/resources/icons/MochyMusic.icns"))
            }

            windows {
                menuGroup = "Mochy Music"
                shortcut = true
                perUserInstall = true
                upgradeUuid = "9f4b3f7c-6a29-4f88-a7c5-61e0c4d9f1a2"
                iconFile.set(project.file("src/main/resources/icons/MochyMusic.ico"))
            }
        }
    }
}
