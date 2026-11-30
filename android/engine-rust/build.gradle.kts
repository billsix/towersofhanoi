// The engine written in Rust, behind the HanoiEngine interface.
//
// The Rust source is not in this Gradle project: it is the repository's rust/ directory
// (rust/hanoigame, and the UniFFI wrapper crate rust/hanoigame-uniffi). Three tasks here
// run cargo on it, always offline and against the committed Cargo.lock:
//
//   cargoBuildHost          the wrapper for the build machine itself (debug profile): the
//                           library the JVM tests load, and the uniffi-bindgen program
//   generateUniffiBindings  the Kotlin bindings, read out of that library
//   cargoNdkBuild           the wrapper for Android (release profile), one .so per ABI,
//                           laid out as a jniLibs directory for :app's rustEngine flavour
//
// They need cargo, cargo-ndk and the NDK, which the image has when it was built with
// USE_RUST_ENGINE=1. Nothing else in the build depends on this module.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

// Where the repository's rust/ directory is: the image mounts it at HANOI_RUST_DIR; in a
// plain checkout it is beside android/.
val rustDirectory: File =
    providers.environmentVariable("HANOI_RUST_DIR").map { path: String -> file(path) }.orNull
        ?: rootDir.resolve("../rust")
val crateDirectory: File = rustDirectory.resolve("hanoigame-uniffi")

// Everything a cargo build reads. A change to any of these files reruns the cargo tasks.
val rustSources: ConfigurableFileTree =
    fileTree(rustDirectory) {
        include("hanoigame/Cargo.toml", "hanoigame/src/**")
        include("hanoigame-uniffi/Cargo.toml", "hanoigame-uniffi/Cargo.lock")
        include("hanoigame-uniffi/uniffi.toml", "hanoigame-uniffi/src/**")
    }

val cargoTargetDirectory: Provider<Directory> = layout.buildDirectory.dir("cargo-target")
val hostLibraryDirectory: Provider<Directory> = cargoTargetDirectory.map { target: Directory -> target.dir("debug") }
val hostLibrary: Provider<RegularFile> =
    hostLibraryDirectory.map { debug: Directory -> debug.file(System.mapLibraryName("hanoigame_uniffi")) }
val bindgenProgram: Provider<RegularFile> =
    hostLibraryDirectory.map { debug: Directory -> debug.file("uniffi-bindgen") }
val bindingsDirectory: Provider<Directory> = layout.buildDirectory.dir("generated/uniffi/kotlin")
val jniLibsDirectory: Provider<Directory> = layout.buildDirectory.dir("jniLibs")

// The ABIs the APK carries: 64-bit ARM devices, and the x86_64 emulator.
val androidAbis: List<String> = listOf("arm64-v8a", "x86_64")

/** What every cargo run here shares: the crate, the target directory, and no network. */
fun Exec.cargoEnvironment() {
    workingDir = crateDirectory
    environment("CARGO_TARGET_DIR", cargoTargetDirectory.get().asFile.path)
    // Also for the `cargo metadata` that uniffi-bindgen runs by itself.
    environment("CARGO_NET_OFFLINE", "true")
    inputs.files(rustSources).withPropertyName("rustSources").withPathSensitivity(PathSensitivity.RELATIVE)
}

val cargoBuildHost: TaskProvider<Exec> =
    tasks.register<Exec>("cargoBuildHost") {
        description = "Builds the UniFFI wrapper crate and uniffi-bindgen for the build machine."
        group = "rust"
        cargoEnvironment()
        commandLine(
            "cargo", "build", "--offline", "--locked",
            "--features", "cli", "--lib", "--bin", "uniffi-bindgen",
        )
        outputs.file(hostLibrary)
        outputs.file(bindgenProgram)
    }

val generateUniffiBindings: TaskProvider<Exec> =
    tasks.register<Exec>("generateUniffiBindings") {
        description = "Generates the Kotlin bindings from the wrapper crate's library."
        group = "rust"
        dependsOn(cargoBuildHost)
        cargoEnvironment()
        inputs.file(hostLibrary)
        // --metadata-no-deps: every exported type is in the one crate, and resolving the
        // metadata of all dependencies would ask for crates of platforms never built here.
        commandLine(
            bindgenProgram.get().asFile.path, "generate", hostLibrary.get().asFile.path,
            "--language", "kotlin", "--no-format", "--metadata-no-deps",
            "--out-dir", bindingsDirectory.get().asFile.path,
        )
        outputs.dir(bindingsDirectory)
        doFirst { delete(bindingsDirectory) }
    }

val cargoNdkBuild: TaskProvider<Exec> =
    tasks.register<Exec>("cargoNdkBuild") {
        description = "Builds the wrapper crate for Android, one library per ABI, as a jniLibs directory."
        group = "rust"
        cargoEnvironment()
        inputs.property("abis", androidAbis)
        inputs.property("minSdk", libs.versions.minSdk.get())
        commandLine(
            listOf("cargo", "ndk") +
                androidAbis.flatMap { abi: String -> listOf("--target", abi) } +
                listOf(
                    "--platform", libs.versions.minSdk.get(),
                    "--output-dir", jniLibsDirectory.get().asFile.path,
                    "build", "--offline", "--locked", "--release", "--lib",
                ),
        )
        outputs.dir(jniLibsDirectory)
        doFirst { delete(jniLibsDirectory) }
    }

sourceSets {
    main {
        kotlin.srcDir(generateUniffiBindings.map { bindingsDirectory.get() })
    }
}

dependencies {
    api(project(":engine-api"))
    // The generated bindings call JNA. Compile-only: the classes are the same everywhere
    // but the native half differs, so each consumer brings its own JNA (the tests here
    // the desktop jar, the app the Android AAR).
    compileOnly(libs.jna)
    testImplementation(libs.jna)
    testImplementation(project(":engine-testkit"))
}

tasks.test {
    dependsOn(cargoBuildHost)
    // Where JNA looks for libhanoigame_uniffi.so.
    systemProperty("jna.library.path", hostLibraryDirectory.get().asFile.path)
    inputs.file(hostLibrary).withPropertyName("hostLibrary")
}
