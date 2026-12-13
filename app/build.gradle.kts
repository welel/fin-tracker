plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "io.github.welel.fintracker"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.welel.fintracker"
        minSdk = 37
        targetSdk = 37
        versionCode = providers.gradleProperty("finTrackerVersionCode").get().toInt()
        versionName = providers.gradleProperty("finTrackerVersionName").get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint { error += "HardcodedText" }
    sourceSets.getByName("androidTest").assets.directories.add("schemas")
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

room { schemaDirectory("$projectDir/schemas") }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.room.runtime)
    implementation(libs.gson)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.json.schema.validator)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
    // Espresso 3.7 uses a public InputManager API on Android 17.
    androidTestImplementation(libs.androidx.test.espresso.core)
}
