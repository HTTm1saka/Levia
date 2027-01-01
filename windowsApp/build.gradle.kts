// SPDX-License-Identifier: GPL-3.0-only

import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.desktop)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(17)
    sourceSets.getByName("main").kotlin.srcDir("../shared/src/composeMain/kotlin")
}

sourceSets.main {
    resources.srcDir("../shared/src/main/engine")
    resources.srcDir("../artwork")
    resources.exclude("convert.png", "home.png", "settings.png", "sunset.gif", "levia.svg", "levia.ico")
}

tasks.withType<JavaExec>().configureEach {
    systemProperty("levia.tools", rootProject.file(".raven-dev").absolutePath)
}
tasks.test {
    systemProperty("levia.tools", rootProject.file(".raven-dev").absolutePath)
}

// This target is Windows x64 only. Preserve JDBC classes, service registration, multi-release metadata and licenses.
val sqliteDistribution = configurations.create("sqliteDistribution") {
    isCanBeConsumed = false
    isTransitive = false
}
val windowsSqlite = tasks.register<Jar>("windowsSqlite") {
    archiveBaseName.set("sqlite-jdbc-windows-x64")
    archiveVersion.set(libs.versions.sqlite.get())
    from({ sqliteDistribution.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF")
        exclude { file ->
            !file.isDirectory && file.path.startsWith("org/sqlite/native/") &&
                !file.path.startsWith("org/sqlite/native/Windows/x86_64/")
        }
    }
    manifest.attributes("Multi-Release" to "true")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

// Keep JNA classes, licenses and the one dispatch library used by the x64 app.
val jnaDistribution = configurations.create("jnaDistribution") { isTransitive = false }
val windowsJna = tasks.register<Jar>("windowsJna") {
    archiveBaseName.set("jna-windows-x64")
    archiveVersion.set(libs.versions.jna.get())
    from({ jnaDistribution.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF")
        exclude { file ->
            file.name.contains("jnidispatch") && file.path != "com/sun/jna/win32-x86-64/jnidispatch.dll"
        }
    }
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.coroutines.swing)
    sqliteDistribution(libs.sqlite.jdbc)
    implementation(files(windowsSqlite))
    jnaDistribution("net.java.dev.jna:jna:${libs.versions.jna.get()}")
    implementation(files(windowsJna))
    implementation(libs.jna.platform) { exclude(group = "net.java.dev.jna", module = "jna") }
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material:material:1.12.2")
    testImplementation(kotlin("test"))
}

tasks.register<JavaExec>("authorizedSmoke") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("org.leviamedia.windows.AuthorizedSmokeKt")
    standardInput = System.`in`
}

val jdk17 = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }
val runtimeModules = listOf("java.base", "java.desktop", "java.logging", "java.sql", "jdk.crypto.ec", "jdk.crypto.mscapi", "jdk.unsupported", "java.prefs")
val linkedRuntime = layout.buildDirectory.dir("compact/runtime")
val compressRuntime = tasks.register<Exec>("compressRuntime") {
    val jdk = jdk17.get().metadata.installationPath
    val target = linkedRuntime.get().asFile
    val expected = projectDir.resolve("build/compact/runtime").absoluteFile
    inputs.file(jdk.file("release"))
    inputs.property("modules", runtimeModules)
    outputs.dir(target)
    // The system Visual C++ Redistributable supplies these DLLs on Windows.
    val systemCrt = listOf("msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll")
    inputs.property("systemCrt", systemCrt)
    doLast {
        systemCrt.forEach { target.resolve("bin").resolve(it).let { dll -> if (dll.exists()) check(dll.delete()) } }
    }
    doFirst {
        check(target.canonicalFile == expected && target.toPath().startsWith(projectDir.toPath()))
        if (target.exists()) check(target.deleteRecursively())
    }
    commandLine(jdk.file("bin/jlink.exe").asFile, "--module-path", jdk.dir("jmods").asFile,
        "--add-modules", runtimeModules.joinToString(","), "--strip-debug", "--no-header-files",
        "--no-man-pages", "--strip-native-commands", "--compress=0", "--output", target)
}

// The Compose plugin assigns its default runtime when it registers packaging tasks.
afterEvaluate {
    tasks.withType<AbstractJPackageTask>().configureEach {
        dependsOn(compressRuntime)
        runtimeImage.set(linkedRuntime)
    }
}

val preparePlayback = tasks.register<Exec>("preparePlayback") {
    inputs.files("src/main/Playback.cs", "../shared/src/main/engine/douyin-playback.js", "../scripts/Prepare-Playback.ps1")
    outputs.dir(rootProject.file(".raven-dev/playback"))
    commandLine("pwsh", "-NoProfile", "-File", rootProject.file("scripts/Prepare-Playback.ps1"))
}
tasks.withType<JavaExec>().configureEach { dependsOn(preparePlayback) }
val quickEntry = tasks.register<Exec>("quickEntry") {
    val dll = layout.buildDirectory.file("native/QuickEntry.dll")
    inputs.files("src/main/QuickEntry.c", "../scripts/Build-QuickEntry.ps1")
    outputs.file(dll)
    commandLine("pwsh", "-NoProfile", "-File", rootProject.file("scripts/Build-QuickEntry.ps1"),
        "-Jdk", jdk17.get().metadata.installationPath.asFile, "-OutputFile", dll.get().asFile)
}
val stageComponents = tasks.register<Sync>("stageComponents") {
    from(quickEntry) { into("common") }
    dependsOn(preparePlayback)
    val localTools = rootProject.layout.projectDirectory.dir(".raven-dev")
    from(localTools) {
        include("node/node.exe", "playback/Playback.exe", "playback/Microsoft.Web.WebView2.*.dll",
            "playback/WebView2Loader.dll", "playback/*.txt", "playback/douyin-playback.js", "python/**", "media/ffmpeg.exe",
            "media/ffprobe.exe", "media/*.dll")
        exclude("python/python.zip", "**/__pycache__/**", "python/msvcp140.dll", "python/vcruntime140.dll", "python/vcruntime140_1.dll")
        into("common/components")
    }
    from(localTools.file("Levia-Third-Party-Notices.zip")) { into("common/licenses") }
    into(layout.buildDirectory.dir("tools"))
    doFirst {
        check(localTools.file("node/node.exe").asFile.isFile && localTools.file("python/python.exe").asFile.isFile &&
            localTools.file("media/ffprobe.exe").asFile.isFile &&
            localTools.file("media/ffmpeg.exe").asFile.isFile) {
            "Run scripts/Prepare-Windows.ps1 before packaging."
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(stageComponents)
}

compose.desktop {
    application {
        mainClass = "org.leviamedia.windows.MainKt"
        val displayVersion = providers.gradleProperty("leviaVersion").get()
        jvmArgs += "-Dlevia.version=$displayVersion"
        // Use Windows' trusted roots and proxy policy for HTTPS, including packaged runtimes.
        jvmArgs += listOf("-Djavax.net.ssl.trustStoreType=Windows-ROOT",
            "-Djavax.net.ssl.trustStore=NONE", "-Djava.net.useSystemProxies=true")
        nativeDistributions {
            // Optional isolated output root, e.g. -PleviaOutputBase=levia020, when the
            // default binaries dir holds a locked leftover installer.
            providers.gradleProperty("leviaOutputBase").orNull?.let {
                outputBaseDir.set(layout.buildDirectory.dir(it))
            }
            targetFormats(TargetFormat.Msi)
            windows.iconFile.set(rootProject.file("artwork/levia.ico"))
            packageName = "Levia"
            packageVersion = displayVersion.substringBefore("-")
            appResourcesRootDir.set(layout.buildDirectory.dir("tools"))
            modules(*runtimeModules.toTypedArray())
        }
    }
}
