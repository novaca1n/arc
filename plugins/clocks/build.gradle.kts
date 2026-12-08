import org.gradle.api.artifacts.type.ArtifactTypeDefinition

plugins {
    id("com.android.library")
}

android {
    namespace = "dev.novacain.arc.clocks"
    compileSdk = 37

    defaultConfig {
        minSdk = 36
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        getByName("main").java.directories.add("src/host/java")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    compileOnly(project(":arc-sdk"))
    compileOnly(project(":faces"))
    compileOnly(files("libs/systemui-clock-api.jar"))
    compileOnly("androidx.constraintlayout:constraintlayout:2.2.1")

    testImplementation(project(":arc-sdk"))
    testImplementation(project(":faces"))
    testImplementation(files("libs/systemui-clock-api.jar"))
    testImplementation("androidx.constraintlayout:constraintlayout:2.2.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.vaadin.external.google:android-json:0.0.20131108.vaadin1")
}

tasks.register("printExtraCompileJars") {
    doLast {
        val view = configurations.getByName("debugCompileClasspath").incoming.artifactView {
            attributes {
                attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "android-classes-jar")
            }
        }
        view.artifacts.artifacts.forEach { artifact ->
            val path = artifact.file.absolutePath
            if (path.contains("constraintlayout")) {
                println(path)
            }
        }
    }
}
