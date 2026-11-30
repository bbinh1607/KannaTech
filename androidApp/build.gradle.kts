import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    target {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
}

android {
    namespace = "loli.kanna"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "loli.kanna"
        minSdk = 30
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["admobAppId"] = "ca-app-pub-3940256099942544~3347511713"
        manifestPlaceholders["admobBannerUnitId"] = "ca-app-pub-3940256099942544/6300978111"
        manifestPlaceholders["adsEnabled"] = false
        manifestPlaceholders["kannaAppLabel"] = "@string/app_name"
        versionCode = 2
        versionName = "1.1"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("debug") {
            manifestPlaceholders["adsEnabled"] = true
            if (providers.gradleProperty("kannaPreview").orNull == "true") {
                applicationIdSuffix = ".preview"
                manifestPlaceholders["kannaAppLabel"] = "Kanna Preview"
            }
        }
        getByName("release") {
            // Production IDs are explicitly supplied via -PADMOB_* properties; never enable live ads by default.
            val productionApp = providers.gradleProperty("ADMOB_APP_ID").orNull
            val productionBanner = providers.gradleProperty("ADMOB_BANNER_ID").orNull
            if (!productionApp.isNullOrBlank() && !productionBanner.isNullOrBlank()) {
                manifestPlaceholders["admobAppId"] = productionApp
                manifestPlaceholders["admobBannerUnitId"] = productionBanner
                manifestPlaceholders["adsEnabled"] = true
            }
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    // KẾT NỐI VỚI MODULE COMPOSE APP VÀ SHARED
    implementation(libs.multiplatform.settings)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.lifecycle.runtimeCompose)
    implementation(projects.composeApp)
    implementation(projects.shared)

    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.uiToolingPreview)
    implementation(libs.compose.icons.extended)
    
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    
    implementation(libs.kotlinx.datetime)
    
    // Koin
    implementation(project.dependencies.platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.compose)

    testImplementation(libs.junit)
    androidTestImplementation(libs.ktor.client.core)
    androidTestImplementation(libs.multiplatform.settings)
    androidTestImplementation(libs.sqldelight.android.driver)
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.testExt.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
