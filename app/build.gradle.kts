plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "power.android"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.abdulali.powermonitor"
        manifestPlaceholders["appLabel"] = "@string/app_name"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "0.1.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    val store = System.getenv("PM_KEYSTORE")
    if (store != null) {
        signingConfigs.create("stable") {
            storeFile = file(store)
            storePassword = System.getenv("PM_STORE_PASSWORD")
            keyAlias = System.getenv("PM_KEY_ALIAS")
            keyPassword = System.getenv("PM_KEY_PASSWORD")
        }
    }
    buildTypes {
        debug {
            if (providers.gradleProperty("dashboardCheck").isPresent) {
                applicationIdSuffix = ".dashboardcheck"
                resValue("string", "check_name", "Power Monitor Check")
                manifestPlaceholders["appLabel"] = "@string/check_name"
            }
        }
        release { if (store != null) signingConfig = signingConfigs.getByName("stable") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    sourceSets["main"].assets.srcDir("../web/dist")
    packaging.resources.excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*")
    testOptions.unitTests.isIncludeAndroidResources = true
    lint { abortOnError = true }
}
kotlin { jvmToolchain(17) }
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

val dashboard by tasks.registering(Exec::class) {
    workingDir("../web")
    inputs.files(fileTree("../web") { exclude("node_modules", "dist", "test-results", "playwright-report") })
    outputs.dir("../web/dist")
    commandLine("npm", "run", "build")
}
tasks.named("preBuild") { dependsOn(dashboard) }

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
}

android.sourceSets["test"].resources.srcDir("schemas")
tasks.withType<Test>().configureEach {
    maxHeapSize = "1280m"
    systemProperty("robolectric.dependency.repo.url","https://repo.maven.apache.org/maven2")
    listOf("https.proxyHost","https.proxyPort","javax.net.ssl.trustStore").forEach { key ->
        System.getProperty(key)?.let { systemProperty(key,it) }
    }
}
