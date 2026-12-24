import com.android.build.api.dsl.LibraryExtension

/**
 * android-media-player core
 * プレーヤーのモデル（再生制御・プレイリスト・チャプター・範囲再生・写真表示の状態）と共通ユーティリティ。
 * View にも Compose にも依存しない。UI は :libPlayer (View版) / :libPlayerCompose (Compose版) が提供する。
 */
plugins {
    alias(libs.plugins.kotlinx.serialization)
    alias(libs.plugins.android.library)
    id("maven-publish")
}

group = "com.github.toyota-m2k"
version="1.0"

configure<LibraryExtension> {
    namespace = "io.github.toyota32k.lib.player.core"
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
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)

    // IPlayerModel が ExoPlayer / DataSource.Factory を公開するため api
    api(libs.media3.exoplayer)
    // Builder#customOkHttpClient() が OkHttpClient を受け取るため api
    api(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    // 写真の読み込み。PhotoImageLoader が ImageLoader / ImageRequest を公開するため api
    api(libs.coil.core)
    implementation(libs.coil.gif)
    implementation(libs.coil.network.okhttp)

    implementation(libs.android.logger)
    // RefBitmap, IDisposable などを公開 API で使用しているため api
    api(libs.android.utilities)

    testImplementation(libs.junit)
}

// ./gradlew publishToMavenLocal
publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "com.github.toyota-m2k"
            artifactId = "android-media-player-core"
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
