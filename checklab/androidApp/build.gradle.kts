import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.koin.android)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    namespace = "com.axzydev.checklab"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.axzydev.checklab"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // Una sola versión para API, web y app: `pnpm version:set` (docs/VERSIONES.md).
        versionCode = providers.gradleProperty("checklab.versionCode").get().toInt()
        versionName = providers.gradleProperty("checklab.version").get()
        // URL del API por build. Emulador: 10.0.2.2 es el localhost de la Mac.
        // Teléfono físico: -Pchecklab.apiUrl=http://<ip-de-la-mac>:4021/api/v1
        val apiUrl = (project.findProperty("checklab.apiUrl") as String?) ?: "http://10.0.2.2:4021/api/v1"
        buildConfigField("String", "API_URL", "\"$apiUrl\"")
    }

    // Dos apps desde el mismo código (ver `core/AppVariant.kt`): clientes y el
    // equipo de CheckLab. La interna no ofrece el login de clientes y viceversa.
    flavorDimensions += "app"
    productFlavors {
        create("client") {
            dimension = "app"
            buildConfigField("String", "APP_VARIANT", "\"client\"")
            resValue("string", "app_name", "CheckLab")
        }
        create("platform") {
            dimension = "app"
            applicationIdSuffix = ".admin"
            buildConfigField("String", "APP_VARIANT", "\"platform\"")
            resValue("string", "app_name", "CheckLab Admin")
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        release {
            // Dominio de producción pendiente: sin -Pchecklab.releaseApiUrl la app avisa que no hay servidor.
            val releaseApi = (project.findProperty("checklab.releaseApiUrl") as String?) ?: ""
            buildConfigField("String", "API_URL", "\"$releaseApi\"")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
}