import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// The desktop app: a thin host like iosApp, but for a JVM window instead of a scene.
// All screens and Koin bindings are shared; see :shared and the iosMain MainViewController.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

/** `version.txt` at the repository root, passed to the app as [io.github.beppe2880.opencodemobile.feature.settings.AppInfo] version. */
val appVersionName = rootProject.file("../version.txt").takeIf { it.exists() }?.readText()?.trim() ?: "dev"

kotlin {
    jvm("desktop") {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
    }

    sourceSets {
        getByName("desktopMain").dependencies {
            implementation(project(":shared"))
            implementation(project(":core:data"))
            implementation(project(":core:domain"))
            implementation(project(":core:api"))
            implementation(project(":feature:settings"))
            implementation(compose.desktop.currentOs)
            implementation(libs.compose.material3)
            implementation(libs.compose.material.icons.extended)
            implementation(libs.koin.core)
            // X11 client messages so the WM owns title-bar drags/maximize when custom
            // decorations are on (see NativeWindowControl); Linux-only at runtime.
            implementation("net.java.dev.jna:jna:5.14.0")
        }
    }
}

compose.desktop {
    application {
        mainClass = "io.github.beppe2880.opencodemobile.desktop.MainKt"
        jvmArgs += "-DopencodeMobile.version=$appVersionName"
        // NativeWindowControl reads AWT's own X display (XToolkit.getDisplay) so it can
        // ungrab the pointer AWT grabbed on press before asking the WM to move the
        // window — the same dance SDL/Chromium do for frameless dragging.
        jvmArgs += "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "opencode-mobile"
            packageVersion = appVersionName
            description = "A desktop client for an OpenCode server: sessions, live chat, permissions and diffs."
            vendor = "OpenCode Mobile contributors"
            linux {
                appCategory = "Development"
                // The AppImage (build-appimage.sh) uses this icon too.
                iconFile = file("src/desktopMain/resources/opencode-mobile.png")
            }
        }
    }
}
