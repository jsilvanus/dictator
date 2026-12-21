import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.add("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

dependencies {
    // Core library
    implementation(project(":dictator-core"))

    // TCR Unified Component Registry
    implementation("dev.aidos.tcr:aidos-tcr:${providers.gradleProperty("aidosTcrVersion").getOrElse("0.1.0")}")

    // Aidos SDK client
    implementation("fi.italeino.aidos.sdk:aidos-sdk-client:${providers.gradleProperty("aidosSdkVersion").getOrElse("0.1.0")}")

    // Compose Multiplatform Desktop
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.7.3")

    // SQLDelight SQLite JVM driver
    implementation("app.cash.sqldelight:sqlite-driver:2.0.1")

    // Koin DI
    implementation("io.insert-koin:koin-core:3.4.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")

    // Logging
    implementation("io.github.aakira:napier:2.6.1")
    implementation("org.slf4j:slf4j-simple:2.0.9")

    // Testing
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
}

compose.desktop {
    application {
        mainClass = "com.dictator.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "DictatorDesktop"
            packageVersion = "0.1.0"
        }
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
