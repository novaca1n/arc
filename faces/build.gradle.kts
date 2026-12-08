// Lockscreen clock faces: Canvas & view rendering with zero SystemUI dependencies so the app preview can render them too.
// Java-only: loaded inside SystemUI, avoiding Kotlin stdlib version mismatches.
plugins {
    id("com.android.library")
}

// Pure OSS resources by default (src/oss-res/res).
// Optional private crDroid font resources can be passed via -PprivateCrdRes=...
val explicitCrdRes = providers.gradleProperty("privateCrdRes").orNull?.let { rootProject.file(it) }
if (explicitCrdRes != null) {
    check(explicitCrdRes.resolve("font").isDirectory) { "Invalid private crDroid resource path: $explicitCrdRes" }
}
android {
    namespace = "com.novacain.arc.faces"
    compileSdk = 37

    defaultConfig {
        minSdk = 36
    }

    sourceSets {
        getByName("main").assets.directories.clear()
        val resOverlay = explicitCrdRes ?: file("src/oss-res/res")
        getByName("release").res.directories.add(resOverlay.absolutePath)
        getByName("debug").res.directories.add(resOverlay.absolutePath)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("com.airbnb.android:lottie:6.7.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.vaadin.external.google:android-json:0.0.20131108.vaadin1")
}
