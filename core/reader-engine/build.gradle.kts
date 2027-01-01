import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

val requiredNdkVersion = "27.3.13750724"
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val resolvedSdkDir: String? = localProps.getProperty("sdk.dir")
    ?: System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")
val resolvedNdkDir: String = localProps.getProperty("ndk.dir")
    ?: System.getenv("ANDROID_NDK_HOME")
    ?: System.getenv("ANDROID_NDK_ROOT")
    ?: resolvedSdkDir?.let { "$it/ndk/$requiredNdkVersion" }
    ?: error("Android NDK $requiredNdkVersion not found. Set sdk.dir/ndk.dir in local.properties or ANDROID_NDK_HOME.")

val osName = System.getProperty("os.name").lowercase()
val hostTag = when {
    osName.contains("win") -> "windows-x86_64"
    osName.contains("mac") -> "darwin-x86_64"
    else -> "linux-x86_64"
}
val ndkBuildExe = if (osName.contains("win")) "ndk-build.cmd" else "ndk-build"
val stripExe = if (osName.contains("win")) "llvm-strip.exe" else "llvm-strip"

val eraPdfOutDir = layout.buildDirectory.dir("generated/jniLibs")
val eraPdfBinaryOut = eraPdfOutDir.map { it.file("arm64-v8a/liberapdf.so") }
val eraPdfNdkWorkDir = layout.buildDirectory.dir("erapdf-ndk")

val buildEraPdfExecutable = tasks.register<Exec>("buildEraPdfExecutable") {
    description = "Builds OpenReadEra erapdf executable for arm64-v8a and packages it as liberapdf.so"
    group = "build"

    inputs.dir(file("src/main/cpp"))
    inputs.dir(rootProject.file("third_party/OpenReadEra/erapdf"))
    inputs.dir(rootProject.file("third_party/OpenReadEra/orebridge"))
    inputs.dir(rootProject.file("third_party/OpenReadEra/orecrop"))
    inputs.dir(rootProject.file("third_party/OpenReadEra/freetype"))
    inputs.dir(rootProject.file("third_party/OpenReadEra/jpeg-turbo"))
    outputs.file(eraPdfBinaryOut)

    val projectRootPath = rootProject.projectDir.absolutePath
    val outDir = eraPdfNdkWorkDir.get().asFile
    val objDir = File(outDir, "obj")
    val libsDir = File(outDir, "libs")
    val targetFile = eraPdfBinaryOut.get().asFile
    val cpus = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

    doFirst {
        outDir.mkdirs()
        targetFile.parentFile.mkdirs()
    }

    commandLine(
        "$resolvedNdkDir/$ndkBuildExe",
        "-j$cpus",
        "NDK_PROJECT_PATH=${project.projectDir.absolutePath}",
        "APP_BUILD_SCRIPT=${project.projectDir.absolutePath}/src/main/cpp/Android.mk",
        "NDK_APPLICATION_MK=${project.projectDir.absolutePath}/src/main/cpp/Application.mk",
        "NDK_OUT=${objDir.absolutePath}",
        "NDK_LIBS_OUT=${libsDir.absolutePath}",
        "OPENREADERA_ROOT=$projectRootPath/third_party/OpenReadEra",
    )

    val stripToolPath = "$resolvedNdkDir/toolchains/llvm/prebuilt/$hostTag/bin/$stripExe"

    doLast {
        val installedBinary = File(libsDir, "arm64-v8a/erapdf")
        val objBinary = File(objDir, "local/arm64-v8a/erapdf")
        val builtBinary = if (installedBinary.exists()) installedBinary else objBinary
        require(builtBinary.exists()) { "Expected built erapdf binary at ${installedBinary.absolutePath} or ${objBinary.absolutePath}" }
        val stripTool = File(stripToolPath)
        if (stripTool.exists() && !installedBinary.exists()) {
            val exitCode = ProcessBuilder(stripTool.absolutePath, "--strip-unneeded", "-o", targetFile.absolutePath, builtBinary.absolutePath)
                .inheritIO()
                .start()
                .waitFor()
            check(exitCode == 0) { "llvm-strip failed with exit code $exitCode" }
        } else {
            builtBinary.copyTo(targetFile, overwrite = true)
        }
        targetFile.setExecutable(true, false)
    }
}

android {
    namespace = "com.mnaggarse.asfara.core.readerengine"
    compileSdk = 37
    ndkVersion = requiredNdkVersion

    defaultConfig {
        minSdk = 24
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.directories.add(eraPdfOutDir.get().asFile.absolutePath)
        }
    }

    androidResources {
        noCompress += "onnx"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

tasks.named("preBuild") {
    dependsOn(buildEraPdfExecutable)
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.onnxruntime.android)
    testImplementation(libs.junit)
}
