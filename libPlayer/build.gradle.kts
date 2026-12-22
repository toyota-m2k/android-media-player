import com.android.build.api.dsl.LibraryExtension

/**
 * android-media-player (View版 UI)
 * モデルは :libPlayerCore にあり、api で再公開する。
 */
plugins {
    alias(libs.plugins.android.library)
    id("maven-publish")
}

group = "com.github.toyota-m2k"
version="1.0"

configure<LibraryExtension> {
    namespace = "io.github.toyota32k.lib.player"
    compileSdk {
        // 37.1 にすると AAR メタデータで利用側にも compileSdk 37.1 以上が要求されるため、37.0 のままにする。
        // （従来の "compileSdkMinor = 1" は効いておらず、実際には 37.0 でコンパイルされていた。37.1 が必要なのは Compose 版だけ）
        version = release(37)
    }

    defaultConfig {
        minSdk = 26

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildFeatures {
        viewBinding = true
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
    // モデル層。既存アプリが従来どおり io.github.toyota32k.lib.player.model.* を使えるよう api で再公開する。
    api(project(":libPlayerCore"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    implementation(libs.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.glide)
    implementation(libs.okhttp)
    implementation(libs.okhttp3.integration)

    implementation(libs.android.logger)
    implementation(libs.android.utilities)
    implementation(libs.android.binding)
    implementation(libs.android.viewex)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

// ./gradlew publishToMavenLocal
publishing {
    publications {
        // Creates a Maven publication called "release".
        register<MavenPublication>("release") {
            groupId = "com.github.toyota-m2k"
            artifactId = "android-media-player"
            version = project.findProperty("githubReleaseTag") as String? ?: "LOCAL"
            afterEvaluate {
                from(components["release"])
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
