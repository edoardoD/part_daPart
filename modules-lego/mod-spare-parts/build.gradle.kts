plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvmToolchain(17)
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(project(":kernel-api"))
            api(project(":modules-lego:mod-tooling"))
        }
    }
}
