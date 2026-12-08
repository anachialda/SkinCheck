import java.net.URI

plugins {
    alias(libs.plugins.android.application)
}

val hostedApiUrl = providers.gradleProperty("skincheckApiUrl").orNull?.let {
    val endpoint = URI.create(it)
    require(endpoint.scheme == "https" && endpoint.host != null &&
        endpoint.userInfo == null && endpoint.rawQuery == null && endpoint.rawFragment == null &&
        (endpoint.rawPath.isNullOrEmpty() || endpoint.rawPath == "/")) {
        "skincheckApiUrl must be an HTTPS origin"
    }
    endpoint.toASCIIString().removeSuffix("/") + "/"
}

android {
    buildFeatures {
        buildConfig = true
    }
    namespace = "com.example.skincheck"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.skincheck"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "SKINCHECK_API_URL", "\"${hostedApiUrl ?: "http://10.0.2.2:3000/"}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core)
    implementation(libs.androidx.recyclerview)
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
