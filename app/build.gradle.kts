import java.util.Properties

plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.compose.compiler)
}

// All absent/blank preserves debug fallback; partial credentials are a configuration error.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun signingValue(vararg names: String): String? =
    names.firstNotNullOfOrNull { localProperties.getProperty(it)?.takeUnless(String::isBlank) }
        ?: names.firstNotNullOfOrNull { System.getenv(it)?.takeUnless(String::isBlank) }
val storeFilePath = signingValue("STORE_FILE")
val storePasswordValue = signingValue("STORE_PASSWORD")
val keyAliasValue = signingValue("KEY_ALIAS")
val keyPasswordValue = signingValue("KEY_PASSWORD", "KEY_PWD")
val signingValues = mapOf(
    "STORE_FILE" to storeFilePath, "STORE_PASSWORD" to storePasswordValue,
    "KEY_ALIAS" to keyAliasValue, "KEY_PASSWORD (or KEY_PWD)" to keyPasswordValue,
)
val hasReleaseSigning = signingValues.values.all { it != null }
require(signingValues.values.all { it == null } || hasReleaseSigning) {
    "Incomplete release signing configuration; missing: " +
        signingValues.filterValues { it == null }.keys.joinToString()
}

android {
    namespace = "io.github.NotWayOut.MIUINavBar"
    compileSdk {
        // miuix 0.9.5 Android AARs require API 37.2 at build time.
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.kangkkkkkkk.hypernavbar"
        minSdk = 31
        targetSdk = 35
        // 版本号默认值，可通过 -PversionCode=xxx / -PversionName=xxx 或同名环境变量覆盖
        // versionCode 为内部版本号（整数），versionName 为外部展示版本号（字符串）
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull()
            ?: System.getenv("VERSION_CODE")?.toIntOrNull() ?: 2
        versionName = (project.findProperty("versionName") as String?)
            ?: System.getenv("VERSION_NAME") ?: "0.2.0"
        val buildTime = System.currentTimeMillis()
        buildConfigField("String", "BUILD_TIME", "\"$buildTime\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            register("release") {
                storeFile = file(requireNotNull(storeFilePath))
                storePassword = storePasswordValue
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
                storeType = "pkcs12"
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles("proguard-rules.pro")
            signingConfig = if (hasReleaseSigning) {
                signingConfigs["release"]
            } else {
                signingConfigs["debug"]
            }
        }
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            merges += "META-INF/xposed/*"
            excludes += setOf(
                "META-INF/*.kotlin_module",
                "META-INF/*.version",
                "META-INF/*.proto",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
            )
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.activity.compose)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.preference)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
