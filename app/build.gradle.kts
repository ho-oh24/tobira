import java.util.Properties

plugins {
    id("com.android.application")
}

val commitCount: Int = providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }
    .standardOutput.asText.get().trim().toInt()

// Offset so builds from the fresh public repository stay ahead of pre-split releases (up to 195).
val versionCodeOffset = 300

// The personal edition (extensions and signing keys) lives in personal/ and is only
// buildable when that directory is there (#82).
val personalDir = rootProject.file("personal")
val hasPersonal = personalDir.resolve("src/main/AndroidManifest.xml").isFile
val personalCommitCount: Int = if (hasPersonal && personalDir.resolve(".git").exists()) {
    providers.exec { commandLine("git", "-C", personalDir.path, "rev-list", "--count", "HEAD") }
        .standardOutput.asText.get().trim().toInt()
} else {
    0
}

data class SigningValues(
    val storeFile: File,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

fun loadSigningProperties(propFile: File): SigningValues? {
    if (!propFile.isFile) return null
    val props = Properties().apply { propFile.inputStream().use(::load) }
    val storePath = props.getProperty("storeFile")?.trim().orEmpty()
    val storePassword = props.getProperty("storePassword")?.trim().orEmpty()
    val keyAlias = props.getProperty("keyAlias")?.trim().orEmpty()
    val keyPassword = props.getProperty("keyPassword")?.trim().orEmpty()
    if (storePath.isEmpty() || storePassword.isEmpty() || keyAlias.isEmpty() || keyPassword.isEmpty()) return null
    val resolved = File(storePath).let { if (it.isAbsolute) it else propFile.parentFile.resolve(storePath) }
    return if (resolved.isFile) SigningValues(resolved, storePassword, keyAlias, keyPassword) else null
}

fun loadEnvSigning(): SigningValues? {
    val storePath = System.getenv("TOBIRA_KEYSTORE_PATH")?.trim().orEmpty()
    val storePassword = System.getenv("TOBIRA_STORE_PASSWORD")?.trim().orEmpty()
    val keyAlias = System.getenv("TOBIRA_KEY_ALIAS")?.trim().orEmpty()
    val keyPassword = System.getenv("TOBIRA_KEY_PASSWORD")?.trim().orEmpty()
    if (storePath.isEmpty() || storePassword.isEmpty() || keyAlias.isEmpty() || keyPassword.isEmpty()) return null
    val resolved = rootProject.file(storePath)
    return if (resolved.isFile) SigningValues(resolved, storePassword, keyAlias, keyPassword) else null
}

val ossSigning: SigningValues? =
    loadSigningProperties(rootProject.file("keystore.properties"))
        ?: loadSigningProperties(personalDir.resolve("keystore/oss-signing.properties"))
        ?: loadEnvSigning()

val personalSigning: SigningValues? =
    if (hasPersonal) loadSigningProperties(personalDir.resolve("keystore/signing.properties")) else null

android {
    namespace = "io.github.hooh24.tobira"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.hooh24.tobira"
        // Android 10: the oldest that saves to Downloads without a storage permission and still
        // gets WebView updates (#84).
        minSdk = 29
        targetSdk = 36
        // Counted from git so every build that reaches the phone is newer than the last; the
        // release tag is v<versionName>, which is what Obtainium compares against the installed app.
        versionCode = versionCodeOffset + commitCount
        versionName = "0.2.$commitCount"
    }

    signingConfigs {
        if (ossSigning != null) {
            create("ossRelease") {
                storeFile = ossSigning.storeFile
                storePassword = ossSigning.storePassword
                keyAlias = ossSigning.keyAlias
                keyPassword = ossSigning.keyPassword
            }
        }
        if (personalSigning != null) {
            create("personal") {
                storeFile = personalSigning.storeFile
                storePassword = personalSigning.storePassword
                keyAlias = personalSigning.keyAlias
                keyPassword = personalSigning.keyPassword
            }
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        create("oss") {
            dimension = "edition"
        }
        if (hasPersonal) {
            create("personal") {
                dimension = "edition"
                // Installed phones update in place, so this must not follow the default id.
                applicationId = "io.github.hooh24.tobira"
                // Includes commits in personal/ so extension-only changes bump the version too.
                val personalTotal = commitCount + personalCommitCount
                versionCode = versionCodeOffset + personalTotal
                versionName = "0.2.$personalTotal"
            }
        }
    }

    if (hasPersonal) {
        sourceSets {
            getByName("personal").setRoot(personalDir.resolve("src/main").path)
            getByName("testPersonal").setRoot(personalDir.resolve("src/test").path)
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (ossSigning != null) {
                signingConfig = signingConfigs.getByName("ossRelease")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
        aidl = true
    }
}

androidComponents {
    // Its own id, so the public debug build can be tried on a phone that has the personal one.
    onVariants(selector().withFlavor("edition" to "oss").withBuildType("debug")) { variant ->
        variant.applicationId.set("io.github.hooh24.tobira.oss")
    }
}

if (personalSigning != null) {
    androidComponents {
        // Debug and release both use the personal key so installed phones update in place
        // and signature permissions keep working.
        onVariants(selector().withFlavor("edition" to "personal")) { variant ->
            variant.signingConfig.setConfig(android.signingConfigs.getByName("personal"))
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.webkit:webkit:1.15.0")
    implementation("com.google.android.material:material:1.12.0")
    // QR reader (#14): Google's scanner UI runs in Play services and needs no camera permission.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
