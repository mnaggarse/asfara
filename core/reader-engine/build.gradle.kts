plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

val ndkDir = "/home/mahmoud/Android/Sdk/ndk/27.3.13750724"
val eraPdfOutDir = layout.buildDirectory.dir("generated/jniLibs")
val eraPdfBinaryOut = eraPdfOutDir.map { it.file("arm64-v8a/liberapdf.so") }
val eraPdfNdkWorkDir = layout.buildDirectory.dir("erapdf-ndk")

val buildEraPdfExecutable = tasks.register<Exec>("buildEraPdfExecutable") {
    description = "Builds OpenReadEra erapdf executable for arm64-v8a and packages it as liberapdf.so"
    group = "build"

    inputs.dir(file("src/main/cpp"))
    inputs.dir(rootProject.file("OpenReadEra/erapdf"))
    inputs.dir(rootProject.file("OpenReadEra/orebridge"))
    inputs.dir(rootProject.file("OpenReadEra/orecrop"))
    inputs.dir(rootProject.file("OpenReadEra/freetype"))
    inputs.dir(rootProject.file("OpenReadEra/jpeg-turbo"))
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
        "$ndkDir/ndk-build",
        "-j$cpus",
        "NDK_PROJECT_PATH=${project.projectDir.absolutePath}",
        "APP_BUILD_SCRIPT=${project.projectDir.absolutePath}/src/main/cpp/Android.mk",
        "NDK_APPLICATION_MK=${project.projectDir.absolutePath}/src/main/cpp/Application.mk",
        "NDK_OUT=${objDir.absolutePath}",
        "NDK_LIBS_OUT=${libsDir.absolutePath}",
        "OPENREADERA_ROOT=$projectRootPath/OpenReadEra",
    )

    val stripToolPath = "$ndkDir/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"

    doLast {
        val installedBinary = File(libsDir, "arm64-v8a/erapdf")
        val objBinary = File(objDir, "local/arm64-v8a/erapdf")
        val builtBinary = if (installedBinary.exists()) installedBinary else objBinary
        require(builtBinary.exists()) { "Expected built erapdf binary at ${installedBinary.absolutePath} or ${objBinary.absolutePath}" }
        val stripTool = File(stripToolPath)
        if (stripTool.exists() && !installedBinary.exists()) {
            ProcessBuilder(stripTool.absolutePath, "--strip-unneeded", "-o", targetFile.absolutePath, builtBinary.absolutePath)
                .inheritIO()
                .start()
                .waitFor()
        } else {
            builtBinary.copyTo(targetFile, overwrite = true)
        }
        targetFile.setExecutable(true, false)
    }
}

android {
    namespace = "com.mnaggarse.kotoby.core.readerengine"
    compileSdk = 37
    ndkVersion = "27.3.13750724"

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
    implementation(libs.androidx.documentfile)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
