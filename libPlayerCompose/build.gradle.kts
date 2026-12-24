import com.android.build.api.dsl.LibraryExtension

/**
 * android-media-player compose
 * Jetpack Compose 版のプレーヤー UI。モデルは :libPlayerCore を使い、View 版 (:libPlayer) には依存しない。
 */
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    id("maven-publish")
}

group = "com.github.toyota-m2k"
version="1.0"

configure<LibraryExtension> {
    namespace = "io.github.toyota32k.lib.player.compose"
    compileSdk {
        // Compose 1.13 は 37.1 以上を要求する。compileSdkMinor = 1 では 37.0 のままになるため minorApiLevel で指定する。
        // （この AAR を使うアプリにも compileSdk 37.1 以上が要求されるが、Compose 1.13 を使う以上どのみち必要）
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    // Composable の引数に PlayerControllerModel などの core の型を使うため api
    api(project(":libPlayerCore"))

    // Modifier, ContentScale などを公開 API で使うため api
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
    implementation(libs.lifecycle.runtime.compose)

    implementation(libs.media3.ui.compose)

    // 写真表示（PhotoContent.ToLoad）
    implementation(libs.coil.compose)

    implementation(libs.android.logger)
}

// ./gradlew publishToMavenLocal
publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "com.github.toyota-m2k"
            artifactId = "android-media-player-compose"
            version = project.findProperty("githubReleaseTag") as String? ?: "LOCAL"
            afterEvaluate {
                from(components["release"])
                // JitPack rewrites the sources entry in .module to "X.jar" (drops "-sources"), so publish that file too.
                artifact(tasks.named("sourceReleaseJar"))
            }
        }
    }
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/toyota-m2k/android-media-player")
            credentials {
                username = project.findProperty("gpr.user") as String? ?: System.getenv("USERNAME")
                password = project.findProperty("gpr.token") as String? ?: System.getenv("TOKEN")
            }
        }
    }
}
