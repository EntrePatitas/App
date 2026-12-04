import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
}

// Valores locales (no se suben al repositorio): ver docs/compilar.md
val locales = Properties().apply {
    val archivo = rootProject.file("local.properties")
    if (archivo.exists()) archivo.inputStream().use { load(it) }
}
fun local(clave: String): String = locales.getProperty(clave)
    ?: System.getenv(clave.uppercase().replace('.', '_'))
    ?: ""

val firma = Properties().apply {
    val ruta = local("firma.properties")
    if (ruta.isNotBlank() && file(ruta).exists()) file(ruta).inputStream().use { load(it) }
}

android {
    namespace = "cl.entrepatitas.app"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "cl.entrepatitas.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        buildConfigField("String", "SUPABASE_URL", "\"${local("supabase.url")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${local("supabase.key")}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${local("google.webClientId")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (firma.getProperty("storeFile") != null) {
            create("release") {
                val ruta = local("firma.properties")
                storeFile = file(ruta).parentFile.resolve(firma.getProperty("storeFile"))
                storePassword = firma.getProperty("storePassword")
                keyAlias = firma.getProperty("keyAlias")
                keyPassword = firma.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Sin ofuscación: supabase-kt, Ktor y kotlinx.serialization usan reflexión.
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/DEPENDENCIES")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    // Backend: Supabase (Auth, PostgREST, Realtime, Storage, Functions)
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.storage)
    implementation(libs.supabase.functions)
    implementation(libs.ktor.client.okhttp)

    // Inyección de dependencias y corrutinas
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    // Mapa (OpenStreetMap con osmdroid)
    implementation(libs.osmdroid)

    // Fotografías: etiquetado asistido, color dominante y metadatos
    implementation(libs.mlkit.image.labeling)
    implementation(libs.mlkit.segmentacion)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.exifinterface)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Notificaciones push
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)

    // Inicio de sesión con Google
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
    implementation(libs.androidx.browser)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
