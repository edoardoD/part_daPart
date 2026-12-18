plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":kernel-api"))
    api(project(":modules-lego:mod-tooling"))
    api(project(":modules-lego:mod-spare-parts"))
    api(project(":modules-lego:mod-customers"))
    api(project(":ui-grid"))
    implementation(libs.kotlinx.coroutines.swing)
}
