import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val moduleApplicationId = "io.github.etkane.motouibi"

android {
    namespace = "io.github.etkane.motouibi"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = moduleApplicationId
        minSdk = 36
        targetSdk = 36
        versionCode = 12
        versionName = "0.2.1 (2026-12-14)"
    }

    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation("com.highcapable.yukihookapi:api:1.3.2")
    ksp("com.highcapable.yukihookapi:ksp-xposed:1.3.2")
    implementation("com.highcapable.kavaref:kavaref-core:1.0.3")
    implementation("com.highcapable.kavaref:kavaref-extension:1.0.3")
    implementation("androidx.annotation:annotation:1.9.1")
    compileOnly("de.robv.android.xposed:api:82")
}
