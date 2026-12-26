// 노트앱(ocr-and-note)을 옮겨 온 모듈. 묶음 이름 kr.ocrnote는 예전 백업을 읽으려고 그대로 둔다
plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    sourceSets["debug"].assets.srcDir("schemas")
    namespace = "kr.ocrnote"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.maxHeapSize = "3g"; it.maxParallelForks = 2 }
        }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("roborazzi.test.record", "true")
    // 작업 034 속도 재기: -Docrnote.perf=full 일 때만 큰 시험 자료로 돈다(docs/034/README.md).
    System.getProperty("ocrnote.perf")?.let { systemProperty("ocrnote.perf", it) }
    outputs.dir(layout.buildDirectory.dir("outputs/roborazzi"))
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// 테스트는 디버그에서 한 번만
tasks.matching { it.name == "testReleaseUnitTest" }.configureEach { enabled = false }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    for (module in listOf("authoring", "brush", "strokes", "rendering", "geometry")) {
        implementation("androidx.ink:ink-$module:1.0.0")
    }
    // 서예펜의 저지연(앞 버퍼) 그리기. ink가 이미 쓰는 판과 같다.
    implementation("androidx.graphics:graphics-core:1.0.4")
    implementation(libs.room.runtime)
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    ksp(libs.room.compiler)
    implementation(project(":core"))
    implementation(project(":kit"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.icons)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    // PDF 만들기·글자층 (기기 안에서만)
    implementation(libs.pdfbox.android)
    // 문서 스캐너와 한글 글자 인식 (Google Play 서비스, 기기 안에서 인식)
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
    implementation("com.google.android.gms:play-services-base:18.5.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-korean:16.0.1")
    // 손글씨를 획으로 읽는다 (한국어 자료를 한 번 받고 기기 안에서 읽는다)
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")

    testImplementation(libs.robolectric)
    testImplementation(libs.junit4)
    testImplementation("androidx.room:room-testing:2.7.1")
    testImplementation(libs.androidx.test.core)
}

// Robolectric runs Android Ink's JNI calls on the host JVM.
// Each Robolectric SDK needs its own native library, extracted by Ink's JVM loader.
val hostInk by configurations.creating
dependencies {
    hostInk("androidx.ink:ink-nativeloader-jvm:1.0.0@jar")
    testRuntimeOnly(files(hostInk))
}
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "androidx.ink", module = "ink-nativeloader")
    exclude(group = "androidx.ink", module = "ink-nativeloader-android")
}
