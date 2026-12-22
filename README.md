# Android Media Player

ExoPlayer（Media3）を利用したビデオ再生用コンポーネントです。
次のような機能が利用できます。
1. ピンチ操作による拡大・縮小
2. 回転
3. スナップショット（PNG）の保存
4. プレイリストによる連続再生
5. チャプターの設定、および、無効チャプターの読み飛ばし
6. 写真（静止画、GIF アニメ）の表示とスライドショー

[android-media-processor](https://github.com/toyota-m2k/android-media-processor)
を組み合わせて使うことで、回転した動画の保存や、無効チャプターのトリミングなどの編集も可能になります。

## モジュール構成

5.0.0 から、次の 3 つのモジュールに分かれています。

| モジュール | artifactId | 内容 |
|---|---|---|
| `libPlayerCore` | `android-media-player-core` | モデル（`PlayerControllerModel`、`IPlayerModel` など）。UI に依存しない。 |
| `libPlayerCompose` | `android-media-player-compose` | Jetpack Compose 版の UI（`VideoPlayer`、`PlayerHost`、`ControlPanel` など）。core を含む。 |
| `libPlayer` | `android-media-player` | View 版の UI（`VideoPlayerView`、`ControlPanel` など）。core を含む。 |

- 新しく使う場合は、Compose 版を使ってください。
- View 版は、既存アプリのために従来どおり提供します。
- 4.x からの移行は [移行ガイド](doc/migration-v5-ja.md) を参照してください。**依存の座標が変わっています。**

## インストール

### settings.gradle.kts
```kotlin
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

### module build.gradle.kts

使うモジュールを、モジュール単位の座標で指定します。

```kotlin
dependencies {
    // Compose 版
    implementation("com.github.toyota-m2k.android-media-player:android-media-player-compose:Tag")
    // View 版
    implementation("com.github.toyota-m2k.android-media-player:android-media-player:Tag")
}
```

- ルートの座標（`com.github.toyota-m2k:android-media-player:Tag`）は使わないでください。5.x では View 版を含みません。
- Compose 版を使う場合は、compileSdk 37.1 以上が必要です（Compose 1.13 の要件）。
  ```kotlin
  android {
      compileSdk {
          release(37) { minorApiLevel = 1 }
      }
  }
  ```

## 使い方（Compose 版）

`PlayerControllerModel` を ViewModel で作り、`VideoPlayer` に渡します。モデルは Activity の再生成をまたいで生き残るので、再生位置や回転の状態は保たれます。

```kotlin
class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    val playerControllerModel = PlayerControllerModel.Builder(application, viewModelScope)
        .supportChapter()
        .supportSnapshot { position, bitmap -> /* bitmap（RefBitmap）を保存する */ }
        .enableRotateLeft()
        .enableRotateRight()
        .enableSeekMedium(1000, 3000)
        .enablePhotoViewer()
        .build()

    override fun onCleared() {
        super.onCleared()
        playerControllerModel.close()
    }
}

@Composable
fun PlayerScreen(vm: PlayerViewModel) {
    VideoPlayer(
        model = vm.playerControllerModel,
        modifier = Modifier.fillMaxSize(),
        onTap = { vm.playerControllerModel.playerModel.togglePlay() },
    )
}
```

再生するソースは `playerModel.setSource(IMediaSource)` で指定します。

### ジェスチャー

`VideoPlayer`（と `PlayerHost`）は、ピンチでの拡大と拡大中のドラッグを自分で処理します。それ以外の操作は、引数のコールバックで受け取ります（View 版で `UtScaleGestureManager` を使って書いていた処理に相当します）。

| 引数 | 操作 |
|---|---|
| `onTap` / `onLongPress` | タップ、長押し |
| `onDoubleTap` | ダブルタップ。指定すると、タップ（`onTap`）はダブルタップでないと分かるまで少し遅れて呼ばれる。拡大のリセットには `{ zoomState.reset() }` を渡す。 |
| `onFlickVertical` / `onFlickHorizontal` | 縦・横のフリック。引数の `Direction`（android-utilities）は、`Start` が上／左、`End` が下／右。2 本指の操作と拡大中は検出しない。 |
| `flickThresholds` | フリックとみなす距離と速度（既定値は View 版と同じ 100dp、2000dp/秒）。 |

```kotlin
val zoomState = rememberPlayerZoomState()
VideoPlayer(
    model = model,
    zoomState = zoomState,
    onTap = { model.playerModel.togglePlay() },
    onDoubleTap = { zoomState.reset() },
    onFlickVertical = { direction ->
        model.setWindowMode(if (direction == Direction.End) WindowMode.FULLSCREEN else WindowMode.NORMAL)
    },
)
```

部品を組み合わせて画面を作ることもできます。

| Composable | 内容 |
|---|---|
| `VideoPlayer` | `PlayerHost` と `ControlPanel` を組み合わせた完成品。音量ボタンで `VolumePanel` を表示する。 |
| `PlayerHost` | 動画と写真の表示。回転、ピンチ拡大（`PlayerZoomState`）、ロード中とエラーの表示を含む。 |
| `ControlPanel` | 再生、シーク、チャプター、回転、スナップショットなどのボタンと、`SliderPanel`。表示するボタンはモデルの設定で決まる。 |
| `SliderPanel` / `PlayerSlider` | 再生位置のスライダー。チャプター、無効チャプター、部分再生範囲を描画する。 |
| `VolumePanel` | ミュートと音量。 |

サンプルは `app` モジュールの `ComposePlayerActivity` です。

## 使い方（View 版）

レイアウトに `VideoPlayerView` を置き、`bindViewModel(model, binder)` でモデルを結び付けます。サンプルは `app` モジュールの `MainActivity` です。

## 依存ライブラリ
- [android-utilities](https://github.com/toyota-m2k/android-utilities)<br>
雑多な便利機能を詰め込んだライブラリ（全モジュール）
- [android-binding](https://github.com/toyota-m2k/android-binding)<br>
View-ViewModelバインディング用ライブラリ（View 版のみ）
- [android-viewex](https://github.com/toyota-m2k/android-viewex)<br>
.NETのViewbox相当のViewなど、汎用的ビューを入れていくライブラリ（View 版のみ）
- [Coil 3](https://coil-kt.github.io/coil/)（Compose 版のみ。写真と GIF アニメの読み込み）
- [Glide](https://github.com/bumptech/glide)（View 版のみ。写真と GIF アニメの読み込み）

## サンプルプログラム
[android-camera](https://github.com/toyota-m2k/android-camera) の `secureCamera` アプリで利用しています。

## License
Apache License 2.0
