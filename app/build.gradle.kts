import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.accounting_app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.toddvibeslop.accounting_app"
        manifestPlaceholders["ledgerLabel"] = "@string/app_name"
        minSdk = 24
        targetSdk = 36
        versionCode = 4018
        versionName = "2.0.9"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    buildTypes {
        release {
            // The original local release uses this machine's Android debug certificate.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
    }
    androidResources { noCompress += listOf("onnx", "txt") }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.compose.foundation:foundation:1.10.3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("top.yukonga.miuix.kmp:miuix:0.8.8")
    implementation("top.yukonga.miuix.kmp:miuix-icons:0.8.8")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.31.0")
    implementation("org.opencv:opencv:4.12.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}

val expectedOcrModelHashes = mapOf(
    "ch_PP-OCRv4_det_infer.onnx" to
        "D2A7720D45A54257208B1E13E36A8479894CB74155A5EFE29462512D42F49DA9",
    "ch_PP-OCRv4_rec_infer.onnx" to
        "48FC40F24F6D2A207A2B1091D3437EB3CC3EB6B676DC3EF9C37384005483683B",
    "ch_ppocr_mobile_v2.0_cls_infer.onnx" to
        "E47ACEDF663230F8863FF1AB0E64DD2D82B838FCEB5957146DAB185A89D6215C",
    "ppocr_keys_v1.txt" to
        "28B2362AD4AB2DC38769AA72FEB535E3A9DDB3FD2A7585A05920E6393B1DC7F7",
)

val verifyOcrModels by tasks.registering {
    val modelDirectory = layout.projectDirectory.dir("src/main/assets/models")
    doLast {
        val digest = MessageDigest.getInstance("SHA-256")
        expectedOcrModelHashes.forEach { (name, expectedHash) ->
            val model = modelDirectory.file(name).asFile
            check(model.isFile) { "Missing OCR model: $name" }
            val actualHash = digest.digest(model.readBytes())
                .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
            check(actualHash.equals(expectedHash, ignoreCase = true)) {
                "OCR model checksum mismatch for $name"
            }
        }
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(verifyOcrModels)
}


// Preserve the signing certificate required for updating existing installations.
val verifyUpgradeSigner by tasks.registering {
    val signing = android.signingConfigs.getByName("debug")
    val file = requireNotNull(signing.storeFile)
    val alias = requireNotNull(signing.keyAlias)
    val expected = "dc92eeed9ca2b7bad1b92dee67148fb9face101adb8b207551c67915018eabf4"
    doLast {
        check(file.isFile) { "Original Android signing keystore is missing." }
        val certificate = KeyStore.getInstance(file, "android".toCharArray()).getCertificate(alias)
        val hash = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            .joinToString("") { "%02x".format(it) }
        check(hash == expected) {
            "Release signer differs from the expected certificate. Restore the signing keystore."
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyUpgradeSigner) }

val verifyReleaseNotices by tasks.registering {
    val directory = layout.projectDirectory.dir("src/main/assets/licenses")
    val classpaths = listOf("releaseRuntimeClasspath", "coreLibraryDesugaring").map { configurations.named(it) }
    doLast {
        val catalog = directory.file("catalog.json").asFile.readText()
        classpaths.flatMap { it.get().resolvedConfiguration.resolvedArtifacts }.forEach {
            val id = it.moduleVersion.id.toString()
            check("\"$id\"" in catalog) { "Missing release notice for $id" }
        }
        Regex("""[\w.-]+\.(?:txt|md)""").findAll(catalog).forEach {
            check(directory.file(it.value).asFile.length() > 0) { "Missing license: ${it.value}" }
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseNotices) }
