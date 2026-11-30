plugins {
    alias(libs.plugins.android.application)
}

// What :engine-rust builds from the Rust source for the rustEngine flavour.
val rustJniLibsDirectory: File = rootDir.resolve("engine-rust/build/jniLibs")
val rustHostLibraryDirectory: File = rootDir.resolve("engine-rust/build/cargo-target/debug")

android {
    namespace = "com.github.billsix.hanoi"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = project.property("APP_ID").toString()
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionName = project.property("VERSION_NAME").toString()
        versionCode = project.property("VERSION_CODE").toString().toInt()
    }

    // The release key never lives in the repository or the image: `make release` mounts the
    // keystore and passes these four variables. Without them a release build is unsigned.
    val signingVariables: List<String> =
        listOf("SIGNING_STORE_FILE", "SIGNING_STORE_PASSWORD", "SIGNING_KEY_ALIAS", "SIGNING_KEY_PASSWORD")
    val hasSigningVariables: Boolean =
        signingVariables.all { name: String -> providers.environmentVariable(name).orNull != null }

    signingConfigs {
        if (hasSigningVariables) {
            register("release") {
                storeFile = file(providers.environmentVariable("SIGNING_STORE_FILE").get())
                storePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasSigningVariables) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    // Which engine stands behind the HanoiEngine interface. The two flavours differ in one
    // source file, game/EngineFactory.kt, and in their dependencies below. The Rust flavour
    // has its own application id, so both can be installed on one device and compared.
    flavorDimensions += "engine"
    productFlavors {
        create("kotlinEngine") {
            dimension = "engine"
        }
        create("rustEngine") {
            dimension = "engine"
            applicationIdSuffix = ".rust"
            versionNameSuffix = "-rust"
            proguardFile("proguard-rust-engine.pro")
            // The ABIs :engine-rust builds the Rust library for. Without the filter the APK
            // would also carry JNA for ABIs that have no engine, and install on them.
            ndk {
                abiFilters += listOf("arm64-v8a", "x86_64")
            }
        }
    }

    buildFeatures {
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        getByName("main").java.directories.add("src/main/kotlin")
        getByName("test").java.directories.add("src/test/kotlin")
        getByName("kotlinEngine").java.directories.add("src/kotlinEngine/kotlin")
        getByName("rustEngine").java.directories.add("src/rustEngine/kotlin")
        // libhanoigame_uniffi.so for each ABI, written by :engine-rust:cargoNdkBuild.
        getByName("rustEngine").jniLibs.directories.add(rustJniLibsDirectory.path)
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(project(":engine-api"))
    "kotlinEngineImplementation"(project(":engine-kotlin"))
    "rustEngineImplementation"(project(":engine-rust"))
    // The UniFFI bindings call JNA; on Android that is the AAR, which carries
    // libjnidispatch.so for every ABI.
    "rustEngineImplementation"(variantOf(libs.jna) { artifactType("aar") })
    // The unit tests run on the build machine, where JNA needs its desktop jar.
    "testRustEngineImplementation"(libs.jna)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.recyclerview)
    testImplementation(libs.junit)
}

// The rustEngine variants package the libraries cargo builds, and their unit tests load
// the build machine's copy through JNA.
tasks.configureEach {
    if (name.startsWith("merge") && name.contains("RustEngine") && name.endsWith("JniLibFolders")) {
        dependsOn(":engine-rust:cargoNdkBuild")
    }
}
tasks.withType<Test>().configureEach {
    if (name.contains("RustEngine")) {
        dependsOn(":engine-rust:cargoBuildHost")
        systemProperty("jna.library.path", rustHostLibraryDirectory.path)
    }
}
