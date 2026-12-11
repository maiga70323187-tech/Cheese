plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pixelpro.anim"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pixelpro.anim"
        minSdk = 26
        targetSdk = 34
        versionCode = 16
        versionName = "3.3.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signature de démonstration (clé debug). Remplacer par une clé de production avant publication.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                // Permet d'utiliser un SDK Robolectric téléchargé à l'avance (réseaux restreints)
                System.getenv("ROBOLECTRIC_DEPS_DIR")?.let { dir ->
                    it.systemProperty("robolectric.offline", "true")
                    it.systemProperty("robolectric.dependency.dir", dir)
                }
            }
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
