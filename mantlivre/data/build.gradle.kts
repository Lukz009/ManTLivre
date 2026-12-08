plugins {
    alias(mihonx.plugins.android.library)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.sqldelight)
    alias(libs.plugins.metro)
}

android {
    namespace = "mantlivre.data"

    sqldelight {
        databases {
            create("MantlivreDatabase") {
                packageName.set("mantlivre.data")
                dialect(libs.sqldelight.sqliteDialect338)
                schemaOutputDirectory.set(project.file("./src/main/sqldelight"))
                generateAsync.set(true)
            }
        }
    }
}

// SQLDelight's generated queries return values that are fine to ignore
tasks.withType<org.jetbrains.kotlin.gradle.tasks.BaseKotlinCompile>().configureEach {
    returnValueCheckerMode = org.jetbrains.kotlin.gradle.dsl.ReturnValueCheckerMode.Check
}

dependencies {
    implementation(libs.metro.runtime)
    implementation(libs.bundles.kotlinx.coroutines)

    implementation(libs.androidx.sqlite.bundled)
    implementation(libs.bundles.sqldelight)

    testImplementation(libs.bundles.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
    // In-memory JVM driver, since the bundled SQLite driver only loads on Android
    testImplementation("app.cash.sqldelight:sqlite-driver:${libs.versions.sqldelight.asProvider().get()}")
}
