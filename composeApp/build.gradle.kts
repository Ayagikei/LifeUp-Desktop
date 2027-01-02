import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    val desktop = jvm("desktop")

    tasks.register<JavaExec>("verifyDesktop") {
        group = "verification"
        description = "Run local contract and Compose checks without a phone."
        val tests = desktop.compilations.getByName("test")
        dependsOn(tests.compileTaskProvider, "desktopProcessResources")
        mainClass.set("net.lifeupapp.app.DesktopChecksKt")
        classpath(tests.output.allOutputs, tests.runtimeDependencyFiles)
    }

    sourceSets {
        val desktopMain by getting

        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material)
            implementation(libs.material3)
            implementation(libs.material.icons)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.lifecycle.runtime.compose)

            implementation(libs.okhttp)
            implementation(libs.okhttp.logging.interceptor)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.jmdns)

            api("org.lighthousegames:logging:1.5.0")
        }
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.vico)
            implementation(libs.kotlinx.coroutines.swing)
            implementation("ch.qos.logback:logback-classic:1.4.11")
        }
    }
}


compose.desktop {
    application {
        mainClass = "net.lifeupapp.app.MainKt"
        nativeDistributions {
            // https://github.com/JetBrains/compose-jb/tree/master/tutorials/Native_distributions_and_local_execution#configuring-included-jdk-modules
            modules("java.instrument", "java.prefs", "jdk.unsupported", "jdk.localedata")
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "LifeUp Desktop"
            packageVersion = "2.0.0"
            macOS {
                iconFile.set(project.file("icon.icns"))
            }
            windows {
                iconFile.set(project.file("icon.ico"))
                dirChooser = true // enables customizing the installation path during installation
                // console = true
                shortcut = true
                perUserInstall = true
                upgradeUuid = "6400cdde-3cb6-4bad-b238-70b02cc8d210"
                menuGroup = "LifeUp Desktop"
            }
            linux {
                iconFile.set(project.file("icon.png"))
            }
        }
        buildTypes.release.proguard {
            configurationFiles.from(project.file("compose-desktop.pro"))
        }
    }
}