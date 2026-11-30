// The tests every engine must pass, written against the HanoiEngine interface, and the
// golden transcripts they replay. Each engine module's test source set depends on this
// module and extends its abstract classes.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

dependencies {
    api(project(":engine-api"))
    api(libs.kotlin.test.junit)
    api(libs.junit)
}
