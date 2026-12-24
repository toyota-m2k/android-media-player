# 4.x から 5.0 への移行ガイド

5.0.0 では、ライブラリを 3 つのモジュールに分けました。

| モジュール | artifactId | 内容 |
|---|---|---|
| `libPlayerCore` | `android-media-player-core` | モデル（`PlayerControllerModel`、`IPlayerModel`、チャプター、写真の読み込みなど）。UI に依存しない。 |
| `libPlayer` | `android-media-player` | 従来の View 版 UI（`VideoPlayerView`、`ControlPanel` など）。core を含む。 |
| `libPlayerCompose` | `android-media-player-compose` | Jetpack Compose 版 UI（`VideoPlayer`、`ControlPanel` など）。core を含む。5.0.0 で追加。 |

View 版を使っている既存アプリは、次の 2 つを変更すれば、これまでどおり動きます。

1. 依存の座標を書き換える（必須）
2. 足りない import を追加する

`IPlayerModel` などを自前で実装している場合は、3. も参照してください。

## 1. 依存の座標（必須）

JitPack のルートの座標（`com.github.toyota-m2k:android-media-player`）は、**View 版を含まなくなりました**。バージョンだけ上げると、`VideoPlayerView` などが見つからずにコンパイルエラーになります。モジュール単位の座標に書き換えてください。

```kotlin
dependencies {
    // 4.x
    // implementation("com.github.toyota-m2k:android-media-player:4.16.3")

    // 5.x（View 版）
    implementation("com.github.toyota-m2k.android-media-player:android-media-player:5.0.0")
}
```

座標の 3 つ目の要素は、Gradle のプロジェクト名（`libPlayer`）ではなく artifactId です。

## 2. import の追加

UI に依存する API（`LiteCommand`、`PlayerView`、`ImageView` を扱うもの）は、モデルのメンバーから View 版の拡張関数・拡張プロパティに移しました。パッケージは従来と同じ `io.github.toyota32k.lib.player.model` ですが、Kotlin では拡張には import が必要なので、使っているファイルに import を追加してください。

| 対象 | 拡張になった API |
|---|---|
| `IPlayerModel` | `associatePlayerView`、`dissociatePlayerView`、`associateNotificationManager`、`attachPhotoView` |
| `PlayerControllerModel` | `commandPlay`、`commandPause`、`commandVolume`、`commandChangeRange`、`commandSeekSmall` / `Medium` / `Large`、`commandStartFrameStepSmall` / `Medium` / `Large`、`commandStopFrameStep`、`commandFullscreen`、`commandPinP`、`commandCollapse`、`commandSnapshot`、`commandRotate`、`commandLockSlider` |
| `PlayerControllerModel.RelativeSeek` | `bind` |
| `IPlaylistHandler` | `commandNext`、`commandPrev` |
| `IChapterHandler` | `commandNextChapter`、`commandPrevChapter` |

例：

```kotlin
import io.github.toyota32k.lib.player.model.commandPlay
import io.github.toyota32k.lib.player.model.associatePlayerView
```

コマンドは、同じモデルに対して常に同じインスタンスを返します（従来どおり、`bindCommand` で複数のビューに結び付けられます）。

## 3. インターフェースを自前で実装している場合

`IPlayerModel`、`IPlaylistHandler`、`IChapterHandler` のメンバーが変わりました（バイナリ互換はありません）。

| インターフェース | 削除 | 追加 |
|---|---|---|
| `IPlayerModel` | `associatePlayerView`、`dissociatePlayerView`、`associateNotificationManager`、`attachPhotoView` | `exoPlayer: StateFlow<ExoPlayer?>`、`photoContent: StateFlow<PhotoContent>`、`onPhotoLoaded(source, width, height, bitmap)`、`onPhotoLoadFailed(source)` |
| `IPlaylistHandler` | `commandNext`、`commandPrev` | `next()`、`previous()` |
| `IChapterHandler` | `commandNextChapter`、`commandPrevChapter` | `nextChapter()`、`prevChapter()` |

`BasicPlayerModel` を継承している場合は、追加分は実装済みです。

### 写真表示の仕組みの変更

4.x では、モデル（`BasicPlayerModel`）が `ImageView` を参照して、写真を直接（または Glide で）描画していました。5.0 では、モデルは表示する内容を `photoContent` として公開し、描画は UI が行います。

- `PhotoContent.Decoded(source, bitmap)`：デコード済みの Bitmap。モデルが参照を持つ。UI は表示している間、自分でも参照を持つ（`RefBitmapHolder` など）。
- `PhotoContent.ToLoad(source, sizeOption)`：UI が画像ローダー（Coil 3。core の `PhotoImageLoader` を参照）で読み込む。読み込めたら `onPhotoLoaded`、失敗したら `onPhotoLoadFailed` を呼ぶ。`onPhotoLoaded` に渡した Bitmap の参照はモデルに移る。

View 版の `attachPhotoView` はこの規約に沿って描画するので、View 版の UI を使っているだけなら変更は要りません。

### Glide の廃止（5.1.0 より後）

View 版も Coil 3 に移行し、Glide への依存をなくしました。

- `IBitmapInfo.cacheHint` と `PhotoContent.ToLoad.cacheHint` は廃止しました。uri をキーにしたキャッシュを使わず、毎回読み込むようにしたため、同じ uri のまま画像を編集しても、古い画像が表示されることはありません。
- `BitmapInfo.useGlide`、`useGlide(file)`、`useGlide(uri)`、`useGlideWithCustomHint(hint)` は非推奨です（引数は無視されます）。`BitmapInfo.useDefaultLoader` に置き換えてください。
- `attachPhotoView` を直接呼んでいて、独自の `OkHttpClient` で写真を読み込む場合は、2 番目の引数に `PlayerControllerModel.okHttpClient` を渡してください（`VideoPlayerView` / `ExoPlayerHost` を使っていれば不要）。
- アプリ側で Glide を使っている場合は、アプリの依存に Glide を直接追加してください。

## Compose 版を使う場合

Compose 版の UI は `android-media-player-compose` に入っています。

```kotlin
dependencies {
    implementation("com.github.toyota-m2k.android-media-player:android-media-player-compose:5.0.0")
}
```

- **compileSdk 37.1 以上が必要です**（Compose 1.13 の要件）。`compileSdk { release(37) { minorApiLevel = 1 } }` のように指定します。core と View 版は 37.0 のままです。
- 写真（GIF アニメを含む）の読み込みには Coil 3（3.4.0）を使います。Glide は使いません。
- 動画は TextureView で描画します（回転のため）。`CAPTURE_PLAYER` 方式のスナップショットも、この TextureView から取ります。

使い方は README を参照してください。
