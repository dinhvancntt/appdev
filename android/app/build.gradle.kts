plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Google's sample ad units: they always fill and never count as real traffic.
val testAdmobAppId = "ca-app-pub-3940256099942544~3347511713"
val testBannerId = "ca-app-pub-3940256099942544/9214589741"
val testInterstitialId = "ca-app-pub-3940256099942544/1033173712"
val testRewardedId = "ca-app-pub-3940256099942544/5224354917"

/** A value from an environment variable or gradle.properties, or null if it's blank. */
fun setting(name: String): String? =
    (System.getenv(name) ?: (findProperty(name) as String?))?.trim()?.takeIf { it.isNotEmpty() }

val admobAppId = setting("ADMOB_APP_ID") ?: testAdmobAppId
val bannerId = setting("ADMOB_BANNER_ID") ?: testBannerId
val interstitialId = setting("ADMOB_INTERSTITIAL_ID") ?: testInterstitialId
val rewardedId = setting("ADMOB_REWARDED_ID") ?: testRewardedId

// Upload key for Google Play. On GitHub it comes from the repository secrets.
val keystorePath = setting("DINOEVO_KEYSTORE")

android {
    namespace = "com.dinoevo.game"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dinoevo.game"
        minSdk = 26
        targetSdk = 36
        // Every GitHub build gets a higher number, which Google Play requires for each upload.
        versionCode = setting("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("upload") {
                storeFile = file(keystorePath)
                storeType = "pkcs12"
                storePassword = setting("DINOEVO_KEYSTORE_PASSWORD")
                keyAlias = setting("DINOEVO_KEY_ALIAS") ?: "upload"
                keyPassword = setting("DINOEVO_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Test ads only while testing, so tapping your own ads can't get the AdMob account banned.
            manifestPlaceholders["admobAppId"] = testAdmobAppId
            buildConfigField("String", "ADMOB_BANNER_ID", "\"$testBannerId\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"$testInterstitialId\"")
            buildConfigField("String", "ADMOB_REWARDED_ID", "\"$testRewardedId\"")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("upload")
            manifestPlaceholders["admobAppId"] = admobAppId
            buildConfigField("String", "ADMOB_BANNER_ID", "\"$bannerId\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"$interstitialId\"")
            buildConfigField("String", "ADMOB_REWARDED_ID", "\"$rewardedId\"")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("com.google.android.gms:play-services-ads:24.4.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
    testImplementation("junit:junit:4.13.2")
}
