# android-media-player モジュール分割と Compose 対応 実装計画

## 目標

現在の単一モジュール `libPlayer` を、次の 3 モジュールに分割する。

| モジュール | 役割 | 依存 |
|---|---|---|
| `:libPlayerCore` | プレーヤーのモデル（再生制御、プレイリスト、チャプター、範囲再生、写真表示の状態）と共通ユーティリティ。**View にも Compose にも依存しない。** | media3-exoplayer, android-utilities, android-logger, kotlinx-serialization |
| `:libPlayer` | 既存の View 版 UI（`VideoPlayerView`、`ControlPanel` など）。`api(project(":libPlayerCore"))` | 上記 + media3-ui, material, glide, android-binding, android-viewex |
| `:libPlayerCompose` | Compose 版 UI | 上記 core + Compose, media3-ui-compose, 画像ローダー |

### 方針

- **既存アプリは、依存関係を変えずにバージョンを上げるだけで動くようにする。** View 版モジュールはディレクトリ名 `libPlayer`、namespace `io.github.toyota32k.lib.player`、artifactId `android-media-player` をそのまま引き継ぎ、core を `api` で再公開する。
- **Kotlin のパッケージ名は変えない。** `io.github.toyota32k.lib.player.model.*` と `...common.*` は、core に移しても同じパッケージのままにする。利用側の import は変わらない。
- **バイナリ互換は保証しない。** `IPlayerModel` などのインターフェースが変わるため、メジャーバージョンを上げる（4.16.x → **5.0.0**）。ソースレベルでは、ほぼ互換を保つ。

## 現状調査の結果

### model / common が UI に依存している箇所（core 化で解消が必要）

| 箇所 | 依存しているもの | 対応（フェーズ 1） |
|---|---|---|
| `IPlayerModel.associatePlayerView / dissociatePlayerView`（`BasicPlayerModel.kt:782`） | `media3.ui.PlayerView` | core は `val player: StateFlow<ExoPlayer?>` を公開する（`killPlayer` / `revivePlayer` に連動して変化）。`associatePlayerView` は View 版モジュールの拡張関数にする。 |
| `IPlayerModel.associateNotificationManager` | `media3.ui.PlayerNotificationManager` | 同上。View 版の拡張関数とし、`player` の Flow を購読して `setPlayer` する。 |
| `IPlayerModel.attachPhotoView(ImageView)`、`BasicPlayerModel.loadPhoto`（Glide で `ImageView` に直接描画） | `ImageView`, Glide | **最大の作業。** 後述の「写真表示の分離」を参照。 |
| `PlayerControllerModel.Builder.build()` の Glide への OkHttp 登録 | Glide | Builder では `OkHttpClient` を保持するだけにし、登録は描画側（View 版モジュール）で行う。 |
| `PlayerControllerModel` の `LiteCommand` 系プロパティ、`RelativeSeek.bind(binder, ..., View, View)` | android-binding, `View` | core はふつうのメソッド（`play()`、`seekRelative()` など）だけを持つ。command 系は View 版モジュールの拡張プロパティにする（後述）。 |
| `IPlaylistHandler.commandNext / commandPrev`、`IChapterHandler.commandNextChapter / commandPrevChapter` | android-binding | 同上。 |
| `PlaylistMediaFeed.videoSources: ObservableList`（private） | android-binding | 非公開なので、`MutableList` に置き換えるだけ。 |
| `common/TpUtils.kt` の `View.measureAndGetSize / setMargin / getActivity` | `View` | View 版モジュールへ移す（パッケージ名は変えない）。 |
| `PlayerControllerModel.SnapshotSource` が使う `R.string.snapshot_*` | リソース | 該当する文字列リソースを core に移す。core 内部の `R` の import を `io.github.toyota32k.lib.player.core.R` に変える。 |

### 利用側アプリが参照しているもの

対象は SecureCamera（android-camera）、android-media-editor、boodroid、sample app。

- 大半は `model.*` と `common.*`（`IMediaSource`、`IChapter`、`Range`、`PlayerControllerModel`、`formatTime` など）。パッケージ名を維持するので影響しない。
- `PlayerControllerModel` の `commandPlay`、`commandPause`、`commandNext`、`commandPrev`、`commandVolume`。拡張プロパティにすれば、ソースは互換のまま。
- `associatePlayerView`、`associateNotificationManager`、`attachPhotoView` が各 1 か所。拡張関数にすれば互換。
- **リソース：** `io.github.toyota32k.lib.player.R.drawable.ic_play / ic_pause / ic_next`（boodroid）と `R.styleable.ControlPanel`（media-editor）。これらは View 版モジュールに残すので、namespace を維持すれば影響しない。
- `ExoPlayerHost.SimpleManipulationTarget`（boodroid）、`VideoPlayerView`、`ControlPanel.createButtonColorStateList`（media-editor）。View 版に残るので影響しない。

## フェーズ 0：準備

1. 作業ブランチを切り、ベースラインを確認する：`./gradlew build`、`:libPlayer:testDebugUnitTest`（`ChapterTest`）、sample app の起動。
2. version catalog に追加するもの：
   - Compose BOM、`compose-ui`、`material3`、`ui-tooling`
   - Kotlin Compose コンパイラプラグイン（`org.jetbrains.kotlin.plugin.compose`）。**AGP 9.5.x に組み込まれた Kotlin のバージョンと一致させる必要がある。** 既存の toml にもコンパイラバージョンの制約についての注記があるので、最初に試す（ステップ 3 のスパイクで確認する）。
   - `androidx.media3:media3-ui-compose`（exoplayer と同じバージョンで揃える）
   - 画像ローダー（フェーズ 2 の判断事項）
3. **スパイク（半日程度）**：空の `:libPlayerCompose` に `PlayerSurface` を 1 つ置き、ビルドと再生ができるか確かめる。リスクの高い 3 点をここで先に潰す。
   - Compose コンパイラプラグインのバージョンが合うか
   - `media3-ui-compose` の API が使えるか（`@UnstableApi` の範囲）
   - `PlayerSurface` から SurfaceView を取得して PixelCopy でキャプチャできるか（スナップショットの `CAPTURE_PLAYER` 用。後述）

### フェーズ 0 の結果（2026-12-22、ブランチ `spike/compose`）

実機（Galaxy Tab S9 / SM-X710、Android 16）で、`ComposeSpikeActivity`（sample app）を使って確認した。

| 確認項目 | 結果 |
|---|---|
| Compose コンパイラプラグイン | **使える。** AGP 9.5.3 に組み込まれた KGP は **2.2.10**（`./gradlew buildEnvironment` で確認）。プラグインを 2.2.10 に合わせれば、Compose BOM 2026.12.00（Compose 1.13.1）と media3-ui-compose 1.11.1 でビルドが通る。メタデータのバージョンエラーは出ない。 |
| compileSdk | **要修正。** Compose 1.13 は compileSdk **37.1** を要求する。既存の `compileSdk { version = release(37); compileSdkMinor = 1 }` は、実際には **37.0** でコンパイルされていた（`compileSdkMinor` が効いていない）。`version = release(37) { minorApiLevel = 1 }` と書けば 37.1 になる。app と libPlayerCompose は修正済み。libPlayer（と将来の core）はフェーズ 1 で直す。 |
| `PlayerSurface` から SurfaceView を取得できるか | **できない。** 公開 API は `PlayerSurface(player, modifier, surfaceType)` と `ContentFrame(player, modifier, surfaceType, contentScale, keepContentOnReset, shutter)` だけ（jar を逆アセンブルして確認）。 |
| 自前の Surface（`CapturablePlayerSurface`） | **動く。** `AndroidView(SurfaceView)` + `player.setVideoSurfaceView()` に、アスペクト比の維持として media3 の `rememberPresentationState` + `Modifier.resizeWithContentScale` を組み合わせた。映像の表示と、PixelCopy によるスナップショット（表示サイズの 2308x1298）を確認した。→ 判断事項 3 は **(a) に決定**。 |
| 公式の `ContentFrame` | 動く。スナップショットが不要な画面では、こちらを使ってよい。 |
| 構成変更をまたいだ再生 | **途切れない。** Player を ViewModel に置き、`recreate()` を 2 回行っても、再生と再生位置（7.5 秒 → 7.55 秒）が続き、新しい Surface にも再接続された。 |
| JitPack の座標（ドキュメントで確認） | 複数モジュール構成では、各モジュールが `com.github.toyota-m2k.android-media-player:<モジュール名>:<tag>` になる。**ルートの座標 `com.github.toyota-m2k:android-media-player:<tag>` は、全モジュールを依存に持つ集約モジュールになる。** → 後述のフェーズ 1-3 を参照。モジュール名が Gradle のプロジェクト名なのか artifactId なのか、maven-publish で指定した groupId がそのまま使われるのかは、ドキュメントに記載がない。ブランチのスナップショットで実際に確かめる必要がある。 |

補足：

- **PixelCopy の解像度。** PixelCopy は「表示サイズ」でキャプチャする。既存の View 版の `CAPTURE_PLAYER` が「一瞬リサイズする」のは、動画本来の解像度で撮るためと思われる。Compose 版でも同じ挙動にするなら、キャプチャの間だけ SurfaceView のサイズを `videoSize` に合わせる処理が必要になる。
- **回転のテスト方法。** Android 16 の大画面端末では、アプリからの `requestedOrientation` が無視される（今回のタブレットでも回転しなかった）。回転のテストは、端末を実際に回すか、`recreate()` で代用する。
- **一時停止中の画面。** 最初のフレームを描画する前に一時停止すると、自前の Surface は黒いままになる。`ContentFrame` にある shutter / `keepContentOnReset` に相当する処理を、自前の Surface にも用意するかどうかを、フェーズ 2 で決める。

## フェーズ 1：core の抽出（挙動は変えない）

ここでは機能を変えない。完了時点で「既存アプリはバージョンを上げるだけで動く」状態にする。

### 1-1. モジュールの新設と移動

- `:libPlayerCore` を作る（namespace は `io.github.toyota32k.lib.player.core`）。`settings.gradle.kts` に include を追加する。
- `model/`、`common/`、`TpLib.kt` を `git mv` で core に移す。`TpUtils` の View 拡張は除く。ディレクトリ構成（Kotlin のパッケージ）は変えない。
- `ChapterTest` を core に移す。
- `libPlayer` の依存を `api(project(":libPlayerCore"))` に変え、core と重複する依存を整理する。

### 1-2. core から UI 依存を取り除く

**a. Player の公開**

```kotlin
// core: IPlayerModel
val player: StateFlow<ExoPlayer?>   // killPlayer で null、revivePlayer で新しいインスタンス

// view: 拡張関数（ソース互換）
fun IPlayerModel.associatePlayerView(pv: PlayerView) { pv.player = player.value }
```

現在の `associatePlayerView` は `withPlayer {}` で、その時点の player を一度設定するだけなので、拡張関数でも挙動は同じになる。`revivePlayer` 後の再設定は、`ExoPlayerHost` が `player` を購読して行う形に改める。

**b. 写真表示の分離（最大の作業）**

現在は `BasicPlayerModel` が `ImageView` への弱参照を持ち、`setImageBitmap` または Glide で直接描画している。これを「モデルが表示内容を状態として出し、描画は UI が行う」形に変える。

```kotlin
// core
sealed interface PhotoContent {
    data object None : PhotoContent
    data class Bitmap(val bitmap: RefBitmap) : PhotoContent          // PhotoLoader が返した Bitmap
    data class Uri(val source: IMediaSource, val sizeOption: PhotoSizeOption) : PhotoContent  // 現在の Glide 経路（GIF アニメなど）
}
val photoContent: StateFlow<PhotoContent>
fun onPhotoRendered(width: Int, height: Int)   // 描画側からの通知 → videoSize と state=Ready を設定
fun onPhotoRenderFailed()                       // → state=Error
```

- 現在 Glide の `RequestListener` の中で行っている `videoSize` と `state` の更新は、描画側から上の 2 つのメソッドで通知してもらう形にする。
- `PhotoSizeOption.FitToImageView` は描画先のサイズが必要なので、描画側で解釈する。
- `BitmapInfo.useGlide` は、意味としては「既定の描画に任せる」なので、名前の変更を検討する。旧名は `@Deprecated` で残す。
- `attachPhotoView(ImageView)` は View 版の拡張関数にする。`photoContent` を購読し、`setImageBitmap` または Glide で描画する。いまの `loadPhoto` の Glide 部分（約 100 行）をそのまま移す。
- **注意：** `RefBitmap` の参照カウントと、「回転時に Glide が Bitmap を recycle して落ちる」問題を避けるための既存の工夫（`BasicPlayerModel.kt:373-433` のコメント）を壊さないこと。Bitmap を表示している間は誰が参照を持つのか、という規約をこのタイミングで明文化する。

**c. Command 系**

- core：`PlayerControllerModel`、`IPlaylistHandler`、`IChapterHandler` からは `LiteCommand` を取り除き、ふつうのメソッドだけにする（`next()`、`previous()`、`nextChapter()` など。多くはすでに存在する）。
- View 版：拡張プロパティでソース互換を保つ。
  ```kotlin
  val PlayerControllerModel.commandPlay: IUnitCommand get() = uiCommands.play
  ```
  `uiCommands` は、モデルごとに一度だけ生成してキャッシュする holder にする（`WeakHashMap<PlayerControllerModel, UiCommands>` など）。
- **ハンドラを持たない `commandVolume`**（UI 間のイベント）と `RelativeSeek.bind` は、純粋に UI の都合なので、View 版側のクラスに移す。利用側の `commandVolume` 1 か所の用途を確認すること。

**d. その他**

- Glide の OkHttp 登録を View 版へ移す（`ExoPlayerHost` の初期化時など）。
- `PlaylistMediaFeed` の `ObservableList` を `MutableList` に置き換える。
- `SnapshotSource` 用の文字列リソースを core に移す。

### 1-3. 公開設定

- 3 つのモジュールそれぞれに `maven-publish` の publication を設定する：`android-media-player`（View 版、artifactId は従来どおり）、`android-media-player-core`、`android-media-player-compose`。groupId は従来どおり `com.github.toyota-m2k`。共通の設定は `buildSrc` または convention plugin にまとめるか、当面はコピーで済ませる。
- **JitPack の座標（2026-12-22、コミット `472ed77c11` で確認済み）。** `jitpack.yml` の install はコメントアウトのままで、既定のビルドで 3 モジュールとも公開された（JitPack が報告したモジュール：`android-media-player`、`android-media-player-core`、`android-media-player-compose`）。
  - モジュール単位の座標は `com.github.toyota-m2k.android-media-player:<artifactId>:<tag>`。**モジュール名は Gradle のプロジェクト名（`libPlayer`）ではなく artifactId**（`libPlayer` では 404）。
    - View 版：`com.github.toyota-m2k.android-media-player:android-media-player:<tag>`
    - core：`com.github.toyota-m2k.android-media-player:android-media-player-core:<tag>`
    - Compose 版：`com.github.toyota-m2k.android-media-player:android-media-player-compose:<tag>`
  - **ルートの座標 `com.github.toyota-m2k:android-media-player:<tag>` は集約 POM になり、その依存は core と Compose 版だけで、View 版を含まない。** View 版の artifactId がリポジトリ名と同じなので、集約 POM と重なって View 版が抜けるためと考えられる。計画時に心配していた「Compose 一式まで入る」よりも悪く、**既存アプリは座標を変えないとビルドできない**。
  - 実際に、boodroid（import 追加済みのコピー）で確認した。
    - バージョンだけ変えた場合（ルートの座標）：`VideoPlayerView` などが見つからず、コンパイルエラー。
    - モジュール単位の座標に変えた場合：`assembleDebug` が成功。依存に入るのは View 版と core だけで、Compose 版は入らない。
  - View 版の POM の `packaging` は `pom` になっているが、Gradle module metadata（`.module`）が AAR を指しているので、Gradle からの解決には問題ない（ローカル公開の POM も同じ）。

  → **既存アプリは、依存の座標を View 版のモジュール単位の座標に書き換える（1 行の変更）。** 計画の (a) で確定。リリースノートと移行ガイドに、ルートの座標のままではビルドできないことを明記する。
- GitHub Packages（`gradle-publish.yml`）では、それぞれの publication が指定どおりの座標で公開される。

### 1-4. 検証

1. `./gradlew build` が通ること。core の unit test（`ChapterTest`）が通ること。
2. sample app で動作確認：動画の再生、シーク、チャプターの移動、範囲再生、写真表示（静止画と GIF アニメ）、回転、拡大、スナップショット（2 つの方式とも）、PiP、全画面、`killPlayer` / `revivePlayer`。
3. `publishToMavenLocal` したものを使って、利用側 3 アプリをビルドする：SecureCamera、android-media-editor、boodroid。**ソースを変更せずに通ること**が合格条件（JitPack 経由の場合は、依存の座標 1 行の書き換えだけを許す。フェーズ 1-3 を参照）。
4. ~~完了したら 5.0.0 としてリリースする。~~ → フェーズ 1 だけでは公開せず、フェーズ 2 とまとめて 5.0.0 としてリリースすることにした（フェーズ 2 の末尾を参照）。

### フェーズ 1 の結果（2026-12-22、ブランチ `spike/compose`、未コミット）

**実装の要点（計画からの差分を含む）**

- Player の公開は、計画の `player` ではなく `exoPlayer: StateFlow<ExoPlayer?>` という名前にした（`BasicPlayerModel` にすでに `protected val player: ExoPlayer?` があり、名前が衝突するため）。`UtManualIncarnateResetableValue` がコンストラクタ内で player を生成するので、`exoPlayer` は `resetablePlayer` より前に宣言する必要がある。
- `PhotoContent` は `None` / `Decoded(source, bitmap)` / `ToLoad(source, sizeOption, cacheHint)` の 3 種類にした。描画側からの通知は `onPhotoLoaded(source, w, h, bitmap)` と `onPhotoLoadFailed(source)`。どちらも `source` を受け取り、すでに別のソースに切り替わっていたら無視する（遅れて届いた Glide の結果で表示が戻るのを防ぐ）。
- **RefBitmap の規約：** `Decoded` の bitmap はモデル（`shownBitmap`）が参照を持つ。描画側が表示に使う間は、自分の `RefBitmapHolder` で addRef する。`onPhotoLoaded` に渡した bitmap の参照はモデルに移る。この規約は `PhotoContent` の KDoc に書いた。
- View 版の描画は `PhotoViewRenderer`（internal）に分けた。`BasicPlayerModel` にあった Glide の処理は、ほぼそのまま移した。Glide への OkHttp 登録は `PhotoViewRenderer.registerOkHttpClient()` に移し、`ExoPlayerHost` から呼ぶ。`PlayerControllerModel` は `okHttpClient` を保持するだけになった。
- Command 系は `PlayerCommands.kt` に拡張プロパティとしてまとめた。モデルごとのキャッシュは `UiObjectStore`（`WeakHashMap`）で持ち、Command からモデルへの参照は `WeakReference` にした（キャッシュがモデルを生かし続けないようにするため）。
- `BitmapInfo.useGlide` の名前は変えていない（今回は互換性を優先した。変えるならフェーズ 3 で）。

**compileSdk は core / View 版とも 37.0 のまま**

ライブラリを 37.1 でビルドすると、AAR メタデータによって利用側にも compileSdk 37.1 以上が強制され、利用側アプリが `checkDebugAarMetadata` で失敗した。そのため、37.1 は Compose 版（と sample app）だけにする。Compose 版を使うアプリは、どのみち 37.1 が必要になる。

**検証結果**

1. `assembleDebug`（全モジュール）と `:libPlayerCore:testDebugUnitTest`（ChapterTest 6 件）：成功。
2. sample app の実機確認（SM-X710、Android 16）：成功。Activity の再生成は、ダークモードの切り替えで起こした（大画面の Android 16 は向きの指定を無視するため）。
   - 動画：表示（`associatePlayerView`）、再生・一時停止（`commandPlay` ほか）、シーク、スナップショット。再生成後も再生位置と表示が保たれ、そのまま再生が続いた。
   - 写真の `Decoded` 経路（既定のローダーが自分で decode する。sample の通常の経路）：表示、再生成 2 回。
   - 写真の `ToLoad` 経路（Glide）：sample の type を一時的に `gif` にして確認した（確認後に元に戻した）。Glide で表示され、`onPhotoLoaded` から画像サイズがレイアウトに反映された。再生成を 4 回しても落ちなかった（以前の「Glide が Bitmap を recycle して落ちる」問題は再発しない）。この写真のスナップショットも取れた。
   - 未確認：GIF アニメ（端末に GIF がなかった）、PiP、全画面、チャプター、`killPlayer` / `revivePlayer`。
3. `publishToMavenLocal -PgithubReleaseTag=5.0.0-LOCAL` の成果物で、利用側 3 アプリのビルド：**import の追加だけで成功した。ソースの変更なしでは通らない。** 移動した API は同じパッケージの拡張関数・拡張プロパティになったので、Kotlin ではそれぞれ import が必要になる。必要だった import は次のとおり（すべて `io.github.toyota32k.lib.player.model` パッケージ）。

   | アプリ | ファイル | 追加する import |
   |---|---|---|
   | SecureCamera | `PlayerActivity.kt` | `commandPause` |
   | android-media-editor（libMediaEditor） | `EditorExoPlayerHost.kt` | `associatePlayerView`、`dissociatePlayerView`、`attachPhotoView` |
   | android-media-editor（libMediaEditor） | `EditorPlayerView.kt` | `commandVolume` |
   | android-media-editor（appMediaEditor） | `MainActivity.kt` | `commandPlay` |
   | boodroid | `MainActivity.kt` | `commandNext` |
   | boodroid | `PlayerNotificationService.kt` | `associateNotificationManager` |

   → 1-4 の合格条件は「**依存の座標の書き換えと、import の追加だけで通ること**」に改める。移行ガイドには上の表をもとに、「移動した API と import 先の一覧」を載せる。

**残作業**

- ~~JitPack で座標の解決を確認する~~：済み（1-3 を参照）。
- ~~スパイク用の変更の後始末~~：済み。`ComposeSpikeActivity` と INTERNET 権限を削除した（スパイクのコードはコミット `d1e85f0` に残っている）。
- ~~`libPlayerCompose` の依存を `:libPlayerCore` に切り替え、publication を設定する~~：済み。artifactId は `android-media-player-compose`。core と compose-ui は `api` で公開する。

## フェーズ 2：Compose 版 UI（`:libPlayerCompose`）

- namespace とパッケージは `io.github.toyota32k.lib.player.compose`。
- core の `StateFlow` を `collectAsStateWithLifecycle()` で読み、操作は core のメソッドを直接呼ぶ。

### 実装する Composable（下にいくほど上位の部品）

| Composable | View 版の対応部品 | 内容と要点 |
|---|---|---|
| `PlayerVideoSurface` | `ExoPlayerHost` の動画部分 | `PlayerSurface(player)`。`videoSize` からアスペクト比を決め、`rotation` を `graphicsLayer` で反映する。`player` が null の間（kill 中）の表示も扱う。 |
| `PlayerPhotoView` | `ExoPlayerHost` の写真部分 | `PhotoContent.Decoded` は `Image(bitmap.asImageBitmap())`、`PhotoContent.ToLoad` は Coil 3 で描く。読み込めたら `onPhotoLoaded(source, w, h, bitmap)`、失敗したら `onPhotoLoadFailed(source)` を呼ぶ（View 版の `PhotoViewRenderer` と同じ規約）。`RefBitmap` の参照は `DisposableEffect` で保持し、解放する。 |
| `Modifier.playerZoom(state)` | `UtManipulationTarget` / `SimpleManipulationTarget` | `detectTransformGestures` と `graphicsLayer` で実装する。`state` から `VisibleAreaParams` を計算する（`ExoPlayerHost.getVisibleAreaParams` の移植。SecureCamera が使っている）。 |
| `PlayerHost` | `ExoPlayerHost` | 上の 3 つを組み合わせる。ロード中、エラー（`errorMessage`）のオーバーレイも含む。 |
| `PlayerSlider` | `PlayerSlider`（901 行） | `Canvas` と `pointerInput` で書き直す。描くもの：再生位置、チャプターの区切り、無効チャプター、再生範囲（`playRange`）、マーカー、ロック状態。**Compose 版で最も工数がかかる部品。** |
| `SliderPanel` | `SliderPanel` | 時間カウンター（`counterInMs` に対応）、拡大スライダー（`supportMagnifySlider`）。 |
| `VolumePanel` | `VolumePanel` | `volume`、`mute`。 |
| `ControlPanel` | `ControlPanel` | `PlayerControllerModel` の各フラグ（seek S/M/L、prev/next、チャプター、範囲、回転、スナップショットとその方式のメニュー、全画面 / PiP / 元に戻す、ロック）に従ってボタンを並べる。長押しでの連続シークは `pointerInput` で実装する。 |
| `VideoPlayer` | `VideoPlayerView` | `PlayerHost` と `ControlPanel` を組み合わせた完成品。外観はスロット引数で差し替えられるようにする。 |

### 判断が必要な事項

1. **画像ローダー（GIF アニメ用）。** **決定：当面は Compose 版だけ Coil 3 を使う**（`coil-compose`、`coil-gif`、`coil-network-okhttp`）。View 版は Glide のままにする。
   - **追記：5.1.0 より後で、View 版も Coil 3 に移行し、Glide と `cacheHint` を廃止した。** 読み込み処理は core の `PhotoImageLoader` に共通化した。
   - minSdk 26 なので、GIF のデコーダーは API 28 以上で `AnimatedImageDecoder`、それ未満で `GifDecoder` を使い分ける。
   - `cacheHint` は `memoryCacheKey` / `diskCacheKey` に、OkHttp は `OkHttpNetworkFetcherFactory` に対応させる。
   - View 版を Coil に移して Glide を外すかどうかは、Compose 版で Coil の実績を積んでから別のマイナーバージョンで判断する。両方の UI を使うアプリには、その間 Glide と Coil の両方が入る。
2. **アイコン。** **決定：Compose 版は `ImageVector` を使う。** View 版のベクタードローアブル（約 30 個の xml）を Kotlin の `ImageVector` 定義に変換し、`PlayerIcons.Play` のような形で Compose 版に持たせる。
   - Compose 版は View 版に依存しないので、View 版の `R.drawable.ic_*` は参照できない。
   - xml を core に移す案は採らない。boodroid が `io.github.toyota32k.lib.player.R.drawable.ic_play` / `ic_pause` / `ic_next` を PiP のボタンに使っており（`MainActivity.kt` 709〜735 行目）、R クラスは非推移的なので、移すとこの参照が壊れる。
   - `ImageVector` なら R クラスにもリソースのマージにも関わらないので、View 版と同じ名前でも衝突しない。xml との二重管理にはなるが、アイコンはほとんど変わらないので許容する。
3. **スナップショット（`CAPTURE_PLAYER`）。** `PlayerSurface` は内部の SurfaceView を公開していない。フェーズ 0 のスパイクで、取得できないことが分かった場合は、次のどちらかにする。
   - (a) `AndroidView(SurfaceView)` と `player.setVideoSurfaceView` で、独自の surface ラッパーを作る
   - (b) Compose 版では `FRAME_EXTRACTOR` だけに対応する

   **フェーズ 0 で (a) に決定**（`PlayerSurface` から SurfaceView は取れず、(a) の方式で動作を確認した）。`IScreenshotProvider`（`takeScreenshot()`）の抽象はすでにあるので、Compose 版はその実装を 1 つ提供すればよい。
4. **全画面 / PiP。** これまでどおり、`windowMode` の状態を公開するだけにして、実際の切り替えはアプリの責務とする。Compose 版のサンプルで実装例を示す。

### 検証

- sample app に Compose 版の Activity を追加し、フェーズ 1 の確認項目を Compose 版でも一通り確認する。
- 回転（構成変更）の前後で、再生位置、拡大状態、写真の表示が保たれることを確認する。
- `PlayerSlider` の座標計算（位置 ↔ 時間、チャプター区間）は純粋な関数に切り出して、unit test を書く。

### フェーズ 2 の結果（2026-12-22、ブランチ `spike/compose`、未コミット）

**実装したもの**（`libPlayerCompose/src/main/java/io/github/toyota32k/lib/player/compose/`）

| ファイル | 内容 |
|---|---|
| `PlayerIcons.kt` | View 版の `ic_*.xml`（`ic_slider_thumb` 以外の 28 個）を `ImageVector` に変換したもの。 |
| `PlayerVideoSurface.kt` | `AndroidView(TextureView)` と `setVideoTextureView`。`IScreenshotSource` を実装し、`TextureView.getBitmap()` でスナップショットを取る。 |
| `PlayerPhotoView.kt` | `Decoded` は `Image`、`ToLoad` は Coil 3 の `AsyncImage`。`onPhotoLoaded` / `onPhotoLoadFailed` を呼ぶ。 |
| `PlayerZoomState.kt` | ピンチ拡大とパンの状態（`rememberSaveable`）、`Modifier.playerZoomGestures`、`visibleAreaParams`。 |
| `PlayerHost.kt` | 上の 3 つを組み合わせる。回転、ロード中とエラーの表示、スナップショット元の登録を含む。 |
| `PlayerSliderGeometry.kt` | スライダーの座標計算（純粋関数）。unit test は `src/test` の `PlayerSliderGeometryTest`（7 件）。 |
| `PlayerSlider.kt` | `Canvas` と `pointerInput` による再実装。配色（`PlayerSliderColors`）と寸法（`PlayerSliderDimensions`）の既定値は View 版の `amp*` 属性の既定値に合わせた。`IMutableChapterList` の変更に追随する。 |
| `SliderPanel.kt` / `VolumePanel.kt` / `ControlPanel.kt` / `VideoPlayer.kt` | View 版の同名の部品に対応する。ボタンの並びと表示・有効の条件は View 版と同じ。 |

**決定・変更した点**

- **動画の描画は TextureView にした**（判断事項 3 の (a) を SurfaceView ではなく TextureView で実装）。View 版と同じく、SurfaceView は回転できないため。スナップショットは PixelCopy ではなく `TextureView.getBitmap()` で取れる。
- **Coil は 3.4.0 に固定する。** 3.5.0 以降は kotlin-stdlib 2.4 以上を要求し（3.7.0 は 2.5.0 を引き込む）、AGP 9.5.3 同梱の Kotlin 2.2 コンパイラーでは metadata を読めずにビルドが失敗する。Kotlin を上げるときに見直す。
- **リピート間隔 0 の相対シークボタン**は、Compose 版ではクリックで 1 回だけシークする。View 版（`RelativeSeek.bind`）はこの場合もクリックで `startFrameStepping` を呼んでおり、停止されないまま末尾までコマ送りを続ける（分割前からの挙動）。View 版の修正は別途判断する。
- `model.volume` の値の範囲は 0〜1（コメントの「0-100」は誤り）。`VolumePanel` は 0〜1 で扱う。

**実機での確認**（SM-X710 / Android 16、サンプルの `ComposePlayerActivity`）

- 動画の表示（縦長動画のアスペクト比）、再生・一時停止、回転、TextureView からのスナップショット、Activity 再生成後の再生継続：PASS
- 写真（Decoded、Coil の ToLoad）の表示と再生成：PASS
- スライダー：タップとドラッグでのシーク、ロック中は操作不可、ロック解除、チャプターのマーカーと区切り線、無効チャプター（レールを消して細線）、再生済み部分の色：PASS
- 無効チャプターに達したら末尾までスキップして停止する：PASS
- シークボタン：クリックで +3 秒、長押しで連続コマ送り（離すと停止）：PASS
- 音量パネル：音量変更、ミュート（両方のアイコンが切り替わる）、パネル外タップで閉じる：PASS
- スナップショット方式のメニュー（長押し）、Extract Frame で元解像度（720x1608）の画像：PASS
- 再生成後もチャプターが保たれる：PASS
- 未確認：ピンチ拡大（adb でマルチタッチができない）、GIF アニメ、`visibleAreaParams`、拡大スライダー（2 分以上の動画が必要）、プレイリストの前後ボタン、全画面 / PiP（サンプルで未設定）、ボタン列の縮小表示（タブレットでは幅が足りる）

**リリース：** 当初の計画（フェーズ 1 を 5.0.0、フェーズ 2 を 5.1.0）をやめ、**フェーズ 1 と 2 をまとめて 5.0.0 としてリリースする**（5.0.0 は未公開だったため）。あわせて、GitHub Packages への公開ワークフロー（`gradle-publish.yml`）の JDK を 17 から 21 に上げた（4.16.3 の公開は「Gradle が Java 17 で動いているが、プロジェクトは Java 21 向け」という Lint のエラーで失敗していた）。

## フェーズ 3：整理と移行

1. **済み**（README と [`migration-v5-ja.md`](migration-v5-ja.md)）。README を 3 モジュール構成に書き直す。新しく使う場合は `core` と `compose`、既存アプリは従来どおり、という使い分けを記載する。移行ガイドも用意する（4.x → 5.x の破壊的変更：`IPlayerModel` を自前で実装している場合の追加メンバー、`BitmapInfo.useGlide` の改名）。
2. View 版の拡張関数や拡張プロパティのうち、ソース互換のためだけに残したものに `@Deprecated` を付けるかどうかを判断する（Compose 移行が進んだ段階で）。
3. 利用側アプリを、規模の小さいものから順に Compose 版へ移す。
4. すべての利用側が移行し終えたら、View 版モジュールを保守のみの扱いにする。

### フェーズ 3 の経過（2026-12-22）

- 利用側 3 アプリ（boodroid、android-media-editor、android-camera）の依存を 5.0.0 に上げた（座標の変更と import の追加のみ）。android-media-editor は 0.19.0 としてリリースした。
- boodroid の MainActivity のプレーヤーを Compose 版（`VideoPlayer`）に置き換えた（`ComposeView` を既存のレイアウトに埋め込む形。ジェスチャーは従来の `UtScaleGestureManager` と同じ操作にした）。その過程で次の 2 件を修正し、**5.0.1** としてリリースした。
  - `PlayerHost`：`LinearLayout` の `layout_weight` で、`ComposeView` が高さ無制限（UNSPECIFIED）で測られると、`Constraints` で表せないサイズになって例外が出ていた。無制限のときは最小値を使うようにした。
  - `PlayerZoomState`：拡大していないのに、上・左方向にドラッグすると `isZoomed` が true になっていた（-0.0 が `Offset.Zero` と一致しない、フィット計算の誤差で 1px 未満の余りが出る、の 2 つが原因）。`clampOffset` で両方を吸収するようにした。
- 利用側（boodroid、android-media-editor、android-camera）のほとんどが、プレーヤー上のフリックを `UtScaleGestureManager` で処理しているため、フリックの検出をライブラリに入れた（**5.1.0**）。`VideoPlayer` / `PlayerHost` に `onFlickVertical` / `onFlickHorizontal`（`Direction` を受け取る）と `flickThresholds` を追加。判定は View 版（`UtGestureInterpreter#onFling`）と同じ（移動量の大きい方の軸で、距離 100dp 超・速度 2000dp/秒 超）。View 版と違い、2 本指の操作と拡大中は検出しない（拡大中のドラッグはスクロールなので）。ダブルタップの既定動作（拡大のリセット）は入れなかった（ダブルタップを有効にするとタップの通知が遅れるため、使わないアプリの挙動が変わる）。

## リスクと対策

| リスク | 対策 |
|---|---|
| Compose コンパイラプラグインと、AGP 9.5.x に組み込まれた Kotlin のバージョンが合わない | **解消済み**（フェーズ 0）。プラグインは 2.2.10 に合わせる。AGP を上げるときは、組み込みの KGP のバージョンを確認してプラグインも上げる。 |
| JitPack の複数モジュール公開で、ルートの座標が全モジュールの集約になる | 既存アプリの依存をモジュール単位の座標に書き換えてもらう（フェーズ 1-3）。ブランチのスナップショットで検証してからタグを切る。 |
| 写真表示を分離するときに、Bitmap の recycle 問題が再発する | 参照の規約を明文化する。回転の繰り返しと、GIF と静止画の切り替えを重点的にテストする。 |
| `media3-ui-compose` が `@UnstableApi` で、API が変わりうる | 使う範囲を `PlayerVideoSurface` に閉じ込め、変更の影響を局所化する。 |
| `IPlayerModel` のメンバー追加で、自前実装の利用側が壊れる | 5.0.0 のメジャー更新として、移行ガイドに記載する。 |

## 作業量の目安

| 作業 | 規模 |
|---|---|
| フェーズ 0（準備とスパイク） | 小 |
| フェーズ 1-1、1-3（モジュール新設、移動、公開設定） | 小〜中 |
| フェーズ 1-2a、c、d（Player の公開、Command、その他） | 中 |
| フェーズ 1-2b（写真表示の分離） | 中〜大 |
| フェーズ 1-4（検証と利用側 3 アプリのビルド） | 中 |
| フェーズ 2：Surface、写真、拡大、Host | 中 |
| フェーズ 2：`PlayerSlider` | 大 |
| フェーズ 2：`ControlPanel`、`SliderPanel`、`VolumePanel`、`VideoPlayer` | 中〜大 |
| フェーズ 3 | 小〜中 |
