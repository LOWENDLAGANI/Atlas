import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val catalogEndpoint: String = (project.findProperty("atlas.catalogEndpoint") as String?).orEmpty()
val supabaseAnonKey: String = (project.findProperty("atlas.supabaseAnonKey") as String?).orEmpty()
// YouTube sign-in keys: -P flags, gradle.properties, or the gitignored youtube.properties file.
val youtubeProps = Properties().apply {
    val file = rootProject.file("youtube.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val googleClientId: String = ((project.findProperty("atlas.googleClientId") as String?)?.takeIf { it.isNotBlank() }
    ?: youtubeProps.getProperty("atlas.googleClientId")).orEmpty()
val googleClientSecret: String = ((project.findProperty("atlas.googleClientSecret") as String?)?.takeIf { it.isNotBlank() }
    ?: youtubeProps.getProperty("atlas.googleClientSecret")).orEmpty()

// App version. CI sets these from the git tag (for example v1.2.3 -> name 1.2.3, code 10203).
val appVersionName: String = (project.findProperty("atlas.versionName") as String?)
    ?.takeIf { it.isNotBlank() } ?: "1.0.0"
val appVersionCode: Int = (project.findProperty("atlas.versionCode") as String?)
    ?.toIntOrNull() ?: 1

/**
 * Release signing is read from gradle.properties, -P flags, or the environment.
 * The repo ships a local development keystore so `assembleRelease` works out of the box.
 * See keystore/README.md: replace it with your own keystore before publishing anything.
 */
// Local release credentials live in keystore/keystore.properties (gitignored).
val localKeystoreProps = Properties().apply {
    val file = rootProject.file("keystore/keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val atlasStoreFile: String = (project.findProperty("atlas.storeFile") as String?)?.takeIf { it.isNotBlank() }
    ?: localKeystoreProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
    ?: "keystore/atlas-release.p12"
val atlasStorePassword: String = System.getenv("ATLAS_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
    ?: localKeystoreProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }
    ?: (project.findProperty("atlas.storePassword") as String?)
    ?: "atlasdev123"
val atlasKeyAlias: String = localKeystoreProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
    ?: (project.findProperty("atlas.keyAlias") as String?)
    ?: "atlas"
val atlasKeyPassword: String = System.getenv("ATLAS_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
    ?: localKeystoreProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }
    ?: (project.findProperty("atlas.keyPassword") as String?)
    ?: atlasStorePassword

android {
    namespace = "com.atlas.stream"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.atlas.stream"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField("String", "CATALOG_ENDPOINT", "\"$catalogEndpoint\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
        buildConfigField("String", "GOOGLE_CLIENT_ID", "\"$googleClientId\"")
        buildConfigField("String", "GOOGLE_CLIENT_SECRET", "\"$googleClientSecret\"")
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file(atlasStoreFile)
            storePassword = atlasStorePassword
            keyAlias = atlasKeyAlias
            keyPassword = atlasKeyPassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.ui)

    implementation(libs.coil.compose)

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
}
