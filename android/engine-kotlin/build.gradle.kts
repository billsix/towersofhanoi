plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

dependencies {
    api(project(":engine-api"))
    testImplementation(project(":engine-testkit"))
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit)
}
