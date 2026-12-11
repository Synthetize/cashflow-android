plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The web app the APK opens. Change it here only (the manifest and the Digital Asset Links read it from here).
val webHost = "expense-manager-v2-two.vercel.app"
val launchUrl = "https://$webHost/"

// Release signing comes from environment variables (GitHub Actions secrets) so the key never sits in the repository.
val keystorePath: String? = System.getenv("CASHFLOW_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }

android {
    namespace = "io.github.synthetize.cashflow"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.synthetize.cashflow"
        minSdk = 24
        targetSdk = 35
        // CI passes the run number, so every build installs over the previous one
        versionCode = (System.getenv("CASHFLOW_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("CASHFLOW_VERSION_NAME") ?: "0.1.0-dev"

        manifestPlaceholders["webHost"] = webHost
        resValue("string", "launch_url", launchUrl)
        resValue(
            "string", "asset_statements",
            """[{ "relation": ["delegate_permission/common.handle_all_urls"], "target": { "namespace": "web", "site": "https://$webHost" } }]"""
        )
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("CASHFLOW_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CASHFLOW_KEY_ALIAS")
                keyPassword = System.getenv("CASHFLOW_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        resValues = true
        buildConfig = true
    }
}

dependencies {
    implementation("com.google.androidbrowserhelper:androidbrowserhelper:2.5.0")
    implementation("androidx.core:core-ktx:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
