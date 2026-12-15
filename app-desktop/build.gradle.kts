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

compose.desktop {
    application {
        mainClass = "it.officina.app.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "OfficinaPlatform"
            packageVersion = "1.0.0"
        }
    }
}
