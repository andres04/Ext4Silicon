import org.gradle.api.tasks.Exec
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)
}

val macNativeDir = layout.projectDirectory.dir("native/macos")
val appResourcesRoot = layout.buildDirectory.dir("app-resources")
val macAppResourcesDir = appResourcesRoot.map { it.dir("macos") }

val buildMacHelperBinaries = tasks.register<Exec>("buildMacHelperBinaries") {
    val isMac = System.getProperty("os.name").orEmpty().contains("Mac", ignoreCase = true)
    val authSource = macNativeDir.file("ext4silicon-auth.swift").asFile
    val helperSource = macNativeDir.file("ext4silicon-helper.swift").asFile
    val outDir = macAppResourcesDir.get().asFile
    onlyIf { isMac }
    inputs.files(helperSource, authSource)
    outputs.files(
        File(outDir, "ext4silicon-helper"),
        File(outDir, "ext4silicon-auth"),
    )
    commandLine(
        "/bin/sh",
        "-c",
        """
        set -e
        mkdir -p "${outDir.absolutePath}"
        /usr/bin/swiftc -O -target arm64-apple-macosx14.0 \
            "${authSource.absolutePath}" \
            -framework LocalAuthentication \
            -o "${outDir.absolutePath}/ext4silicon-auth"
        /usr/bin/swiftc -O -target arm64-apple-macosx14.0 \
            "${helperSource.absolutePath}" \
            -o "${outDir.absolutePath}/ext4silicon-helper"
        chmod 755 "${outDir.absolutePath}/ext4silicon-auth" "${outDir.absolutePath}/ext4silicon-helper"
        """.trimIndent(),
    )
}

tasks.matching { it.name.startsWith("prepareAppResources") }.configureEach {
    dependsOn(buildMacHelperBinaries)
}

compose.desktop {
    application {
        mainClass = "io.github.andres04.ext4silicon.MainKt"

        jvmArgs(
            "-Xms16m",
            "-Xmx96m",
            "-XX:+UseSerialGC",
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=25",
            "-XX:+TieredCompilation",
            "-XX:TieredStopAtLevel=1",
            "-XX:ReservedCodeCacheSize=32m",
            "-XX:MaxMetaspaceSize=96m",
        )

        buildTypes.release.proguard {
            isEnabled.set(true)
            obfuscate.set(false)
            configurationFiles.from(project.file("proguard-rules.pro"))
        }

        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "Ext4Silicon"
            packageVersion = providers.gradleProperty("appVersion").orElse("1.0.0").get()
            description = "Mount Linux ext4 and encrypted drives on macOS (Apple Silicon)"
            vendor = "Andrés Escobar"
            copyright = "© 2026 Andrés Escobar"
            appResourcesRootDir.set(appResourcesRoot)
            modules(
                "java.instrument",
                "java.logging",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "jdk.crypto.ec",
                "jdk.unsupported",
            )

            macOS {
                bundleID = "io.github.andres04.ext4silicon"
                dockName = "Ext4Silicon"
                iconFile.set(project.file("src/main/resources/Ext4Silicon.icns"))
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSLocalNetworkUsageDescription</key>
                        <string>Ext4Silicon connects to its local Alpine Linux microVM over macOS vmnet to mount ext4 drives in Finder.</string>
                    """.trimIndent()
                }
            }
        }
    }
}
