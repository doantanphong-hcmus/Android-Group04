plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.ksp)
    id("org.jlleitschuh.gradle.ktlint")
}

val apiBaseUrl =
    providers
        .gradleProperty("TANG_KINH_CAC_API_BASE_URL")
        .orElse("http://10.0.2.2:8000/api/v1/")
        .get()
        .let { value -> if (value.endsWith('/')) value else "$value/" }

android {
    namespace = "com.tangkinhcac.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.tangkinhcac.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        // Override with -PTANG_KINH_CAC_API_BASE_URL=https://host/api/v1/ for another environment.
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")

        // Public sign-in IDs live in gradle.properties; the server holds the matching secrets.
        val googleWebClientId = providers.gradleProperty("TANG_KINH_CAC_GOOGLE_WEB_CLIENT_ID").get()
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
        manifestPlaceholders["facebookAppId"] = providers.gradleProperty("TANG_KINH_CAC_FACEBOOK_APP_ID").get()
        manifestPlaceholders["facebookClientToken"] =
            providers.gradleProperty("TANG_KINH_CAC_FACEBOOK_CLIENT_TOKEN").get()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Every machine signs debug builds with the same key, so sign-in providers need one fingerprint.
        getByName("debug") {
            storeFile = file("debug.keystore")
        }
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
    }
    bundle {
        language {
            // The in-app language picker needs every translation available offline.
            enableSplit = false
        }
    }
    lint {
        disable += "AndroidGradlePluginVersion"
        disable += "GradleDependency"
        // The generated adaptive launcher intentionally coexists with density-specific bitmap fallbacks.
        disable += "IconXmlAndPng"
        warningsAsErrors = true
    }
}

ktlint {
    android.set(true)
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.sqlite.framework)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.gson)
    implementation(libs.zxing.core)
    implementation(libs.mlkit.barcode)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.facebook.login)
    ksp(libs.androidx.room.compiler)
}
