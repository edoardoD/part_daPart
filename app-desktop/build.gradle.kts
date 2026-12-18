import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":kernel-api"))
    implementation(project(":kernel-domain"))
    implementation(project(":modules-lego:mod-tooling"))
    implementation(project(":modules-lego:mod-spare-parts"))
    implementation(project(":modules-lego:mod-customers"))
    implementation(project(":adapters:adapter-sqlite"))
    implementation(project(":adapters:adapter-vault-local"))
    implementation(project(":adapters:adapter-licensing"))
    implementation(project(":kernel-cnc"))
    implementation(project(":ui-grid"))
    implementation(project(":desktop-ui"))
    implementation(libs.koin.core)
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnitPlatform()
}

val resolvedPackageVersion = (project.findProperty("appVersion") as? String)
    ?.trim()
    ?.removePrefix("v")
    ?.substringBefore("-")
    ?.takeIf { it.matches(Regex("""\d+\.\d+\.\d+""")) }
    ?: "1.0.0"

compose.desktop {
    application {
        mainClass = "it.officina.app.MainKt"
        jvmArgs += listOf(
            "-Xmx1024m",
            "-Dfile.encoding=UTF-8",
        )
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "OfficinaPlatform"
            packageVersion = resolvedPackageVersion
            description = "Piattaforma Industriale Gestione Part-Program CNC, Piazzamenti & Attrezzaggio"
            vendor = "Officina CNC Platform"
            // Essential JDK modules required at runtime by SQLite JDBC, Ed25519 JCA, and HTTP Licensing Gateway
            modules(
                "java.sql",
                "jdk.crypto.ec",
                "java.net.http",
                "java.naming",
                "java.management",
            )
            windows {
                menuGroup = "Officina CNC Platform"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                // Stable Windows Installer UpgradeCode so future .msi releases upgrade in-place without losing SQLite/Vault data
                upgradeUuid = "7e4c9a12-83d1-4b6f-9c21-54a8d2e109f4"
            }
            macOS {
                bundleID = "it.officina.platform.desktop"
            }
            linux {
                shortcut = true
                menuGroup = "Utility"
            }
        }
    }
}
