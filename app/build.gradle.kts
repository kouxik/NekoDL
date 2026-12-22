plugins {
    id("com.android.application")
    id("com.chaquo.python")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Build standalone APKs so Chaquopy's ABI-specific assets match every native library.
val phoneAbis = when (providers.gradleProperty("phone").orNull ?: "universal") {
    "arm64" -> listOf("arm64-v8a")
    "arm32" -> listOf("armeabi-v7a")
    "universal" -> listOf("arm64-v8a", "armeabi-v7a")
    else -> error("Expected -Pphone=universal, arm64 or arm32")
}

android {
    namespace = "dev.nekodl"
    compileSdk = 35
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = "dev.nekodl"
        resValue("string", "launcher_name", "NekoDL")
        minSdk = 29
        targetSdk = 35
        versionCode = providers.environmentVariable("NEKO_BUILD").orNull?.toInt() ?: 1
        versionName = "0.1.$versionCode"
        ndk { abiFilters += phoneAbis }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes.getByName("release") {
        isDebuggable = false
        isMinifyEnabled = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        if (providers.gradleProperty("preview").isPresent) {
            applicationIdSuffix = ".preview"
            resValue("string", "launcher_name", "NekoDL Preview")
        }
    }
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("rustJni"))
}
kotlin { jvmToolchain(17) }

val buildEngine by tasks.registering(Exec::class) {
    workingDir(rootDir)
    commandLine(listOf("bash", "scripts/android.sh") + phoneAbis)
    inputs.files(rootProject.fileTree("engine/src"), rootProject.file("Cargo.lock"),
        rootProject.file("Cargo.toml"), rootProject.file("engine/Cargo.toml"),
        rootProject.file("rust-toolchain.toml"), rootProject.file("scripts/android.sh"))
    inputs.property("abis", phoneAbis)
    phoneAbis.forEach { abi -> outputs.file(layout.buildDirectory.file("rustJni/$abi/libnekodl.so")) }
}
tasks.named("preBuild").configure { dependsOn(buildEngine) }

dependencies {
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.compose.material:material-icons-core")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    testImplementation("junit:junit:4.13.2")
}

val buildHostEngine by tasks.registering(Exec::class) {
    workingDir(rootDir)
    commandLine("cargo", "build", "--locked")
}
tasks.withType<Test>().configureEach {
    dependsOn(buildHostEngine)
    systemProperty("java.library.path", rootProject.file("target/debug").absolutePath)
}

chaquopy {
    defaultConfig {
        version = "3.11"
        pip {
            options("--only-binary", ":all:", "--require-hashes")
            install("-r", "src/main/python/requirements.txt")
        }
    }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
