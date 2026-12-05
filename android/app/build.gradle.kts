plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.dealsmasr.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dealsmasr.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 81
        versionName = "6.12.2"
        // phones only (ARM): drops the emulator/Chromebook (x86) copies of the native libraries — about 14 MB smaller.
        // The emulator test build keeps them.
        if (!project.hasProperty("qa")) ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        val apiBaseUrl = (project.findProperty("apiBaseUrl") as String?).orEmpty()
        buildConfigField("String", "DEFAULT_API_URL", "\"$apiBaseUrl\"")
        // Supabase project URL + public anon/publishable key (not secret; data is protected by RLS).
        // Supplied via -PsupabaseUrl / -PsupabaseAnonKey or env SUPABASE_URL / SUPABASE_ANON_KEY — never committed.
        fun prop(name: String, env: String) = ((project.findProperty(name) as String?) ?: System.getenv(env)).orEmpty().trim()
        // CI run number of this build: the app compares it with the newest published APK to offer an update
        buildConfigField("int", "BUILD_RUN", (System.getenv("GITHUB_RUN_NUMBER") ?: "0").toIntOrNull()?.toString() ?: "0")
        // QA build only (CI test run on an emulator): lets the test sign in a throw-away test account from the launch intent
        buildConfigField("boolean", "QA_LOGIN", if (project.hasProperty("qa")) "true" else "false")
        buildConfigField("String", "SUPABASE_URL", "\"${prop("supabaseUrl", "SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${prop("supabaseAnonKey", "SUPABASE_ANON_KEY")}\"")
        // Firebase (push). Public client identifiers, injected by CI from the Firebase project; empty = push disabled.
        buildConfigField("String", "FIREBASE_API_KEY", "\"${prop("firebaseApiKey", "FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_APP_ID", "\"${prop("firebaseAppId", "FIREBASE_APP_ID")}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${prop("firebaseProjectId", "FIREBASE_PROJECT_ID")}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${prop("firebaseSenderId", "FIREBASE_SENDER_ID")}\"")
    }

    // Fixed debug key (not a secret) so every CI build can update the previously installed app.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    // store upload key: only on the store-release workflow (file + password from the Supabase Vault, never in the repo)
    System.getenv("UPLOAD_KEYSTORE")?.takeIf { file(it).exists() }?.let { ks ->
        signingConfigs.create("upload") {
            storeFile = file(ks)
            storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("UPLOAD_KEY_ALIAS")
            keyPassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
            // the app customers install is this build: no debugging hooks → Compose / lists run much faster
            isDebuggable = false
            isJniDebuggable = false
            manifestPlaceholders["cleartext"] = "true"
        }
        release {
            signingConfigs.findByName("upload")?.let { signingConfig = it }
            // no code shrinking yet: the app relies on reflection (serialization, GeckoView); same code as the tested APK
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            manifestPlaceholders["cleartext"] = "false"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint { checkReleaseBuilds = false }   // the non-debuggable build triggers lint's 'vital' pass, which crashes in this lint version
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs.useLegacyPackaging = true   // compress native libraries (the SHEIN engine is large) — much smaller download
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation("com.google.android.play:review-ktx:2.0.2")   // Google Play in-app rating card (free)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")   // pre-compiles the app's startup / scrolling code on install
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:[136.0,141.0)")   // SHEIN tab engine (stable line that builds with compileSdk 35; 64-bit ARM phones)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.security.crypto)
    implementation(libs.firebase.messaging)
    implementation(libs.mlkit.translate)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.browser)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
