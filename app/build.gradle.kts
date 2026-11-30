plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Número de compilación de GitHub Actions: hace que cada APK nuevo sea una actualización del anterior.
val numeroCompilacion = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
val rutaFirma: String? = System.getenv("KEYSTORE_PATH")

android {
    namespace = "com.mismensajes.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mismensajes.app"
        minSdk = 29          // Android 10 (lo nuevo se usa con controles por versión)
        targetSdk = 35
        versionCode = numeroCompilacion
        // Lo define el workflow según el tag (ej. 0.0.1); en compilaciones de prueba queda "prueba-N".
        versionName = System.getenv("VERSION_NAME") ?: "prueba-$numeroCompilacion"
    }

    signingConfigs {
        create("fija") {
            if (rutaFirma != null) {
                storeFile = file(rutaFirma)
                storePassword = System.getenv("KEYSTORE_PASS")
                keyAlias = System.getenv("KEYSTORE_ALIAS")?.takeIf { it.isNotBlank() } ?: "recordatorios"
                keyPassword = System.getenv("KEYSTORE_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Con el secreto cargado se firma siempre con la misma clave (permite actualizar sin desinstalar).
            signingConfig = if (rutaFirma != null) signingConfigs.getByName("fija")
                            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
        // Lint solo se corre en el paso "Revisar funciones nuevas" del workflow: busca llamadas a
        // funciones de Android más nuevas que minSdk sin control de versión (en :app y en :nucleo).
        checkOnly += "NewApi"
        checkDependencies = true
    }
}

dependencies {
    implementation(project(":nucleo"))
}
