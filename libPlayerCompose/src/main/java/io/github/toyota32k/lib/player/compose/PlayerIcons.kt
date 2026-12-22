package io.github.toyota32k.lib.player.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Compose 版プレーヤーのアイコン。
 *
 * View 版 (libPlayer/src/main/res/drawable/ic_*.xml) のベクタードローアブルを ImageVector に変換したもの。
 * R クラスに依存しないので、View 版と同じ名前でもリソースの衝突は起きない。
 * どれも単一パスの塗りつぶし（黒）なので、Icon(tint=...) で色を付けて使う。
 * 「戻る」方向のシークボタンは、View 版と同様に SeekForward* を左右反転（graphicsLayer(scaleX=-1f)）して使う。
 *
 * このファイルは xml から機械的に生成した。アイコンを変えるときは xml と両方を直すこと。
 */
object PlayerIcons {
    private fun icon(name: String, size: Float, viewportWidth: Float, viewportHeight: Float, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = size.dp,
            defaultHeight = size.dp,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
        ).addPath(pathData = addPathNodes(pathData), fill = SolidColor(Color.Black)).build()

    val Camera: ImageVector by lazy { icon("Camera", 30f, 24f, 24f, "M4,4H7L9,2H15L17,4H20A2,2 0 0,1 22,6V18A2,2 0 0,1 20,20H4A2,2 0 0,1 2,18V6A2,2 0 0,1 4,4M12,7A5,5 0 0,0 7,12A5,5 0 0,0 12,17A5,5 0 0,0 17,12A5,5 0 0,0 12,7M12,9A3,3 0 0,1 15,12A3,3 0 0,1 12,15A3,3 0 0,1 9,12A3,3 0 0,1 12,9Z") }
    val Close: ImageVector by lazy { icon("Close", 24f, 24f, 24f, "M19,6.41L17.59,5L12,10.59L6.41,5L5,6.41L10.59,12L5,17.59L6.41,19L12,13.41L17.59,19L19,17.59L13.41,12L19,6.41Z") }
    val Collapse: ImageVector by lazy { icon("Collapse", 24f, 24f, 24f, "M19.5,3.09L15,7.59V4H13V11H20V9H16.41L20.91,4.5L19.5,3.09M4,13V15H7.59L3.09,19.5L4.5,20.91L9,16.41V20H11V13H4Z") }
    val Fullscreen: ImageVector by lazy { icon("Fullscreen", 24f, 24f, 24f, "M10,21V19H6.41L10.91,14.5L9.5,13.09L5,17.59V14H3V21H10M14.5,10.91L19,6.41V10H21V3H14V5H17.59L13.09,9.5L14.5,10.91Z") }
    val Locked: ImageVector by lazy { icon("Locked", 24f, 24f, 24f, "M12,17A2,2 0 0,0 14,15C14,13.89 13.1,13 12,13A2,2 0 0,0 10,15A2,2 0 0,0 12,17M18,8A2,2 0 0,1 20,10V20A2,2 0 0,1 18,22H6A2,2 0 0,1 4,20V10C4,8.89 4.9,8 6,8H7V6A5,5 0 0,1 12,1A5,5 0 0,1 17,6V8H18M12,3A3,3 0 0,0 9,6V8H15V6A3,3 0 0,0 12,3Z") }
    val Magnifier: ImageVector by lazy { icon("Magnifier", 24f, 24f, 24f, "M 9.5 3A 6.5,6.5,0,0,1,16,9.5C 16 11.11 15.41 12.59 14.44 13.73L 14.71 14H 15.5L 20.5 19 19 20.5 14 15.5V 14.71L 13.73 14.44C 12.59 15.41 11.11 16 9.5 16A 6.5,6.5,0,0,1,3,9.5 6.5,6.5,0,0,1,9.5,3M 9.5 5C 7 5 5 7 5 9.5 5 12 7 14 9.5 14 12 14 14 12 14 9.5 14 7 12 5 9.5 5Z") }
    val Marker: ImageVector by lazy { icon("Marker", 24f, 24f, 24f, "M12,2L4.5,20.29L5.21,21L12,18L18.79,21L19.5,20.29L12,2Z") }
    val Next: ImageVector by lazy { icon("Next", 24f, 24f, 24f, "M8.59,16.58L13.17,12L8.59,7.41L10,6L16,12L10,18L8.59,16.58Z") }
    val NextChapter: ImageVector by lazy { icon("NextChapter", 30f, 24f, 24f, "M16,18H18V6H16M6,18L14.5,12L6,6V18Z") }
    val NextRange: ImageVector by lazy { icon("NextRange", 24f, 24f, 24f, "M 5.18 21.16L 14.34 12 5.18 2.82 8 0 20 12 8 24 5.18 21.16Z") }
    val Pause: ImageVector by lazy { icon("Pause", 40f, 24.0f, 24.0f, "M6,19h4L10,5L6,5v14zM14,5v14h4L18,5h-4z") }
    val Pinp: ImageVector by lazy { icon("Pinp", 24f, 24f, 24f, "M 19 11H 11V 17H 19V 11M 23 19V 5C 23 3.88 22.1 3 21 3H 3A 2,2,0,0,0,1,5V 19A 2,2,0,0,0,3,21H 21A 2,2,0,0,0,23,19M 21 19H 3V 4.97H 21V 19Z") }
    val Play: ImageVector by lazy { icon("Play", 40f, 24f, 24f, "M8,5.14V19.14L19,12.14L8,5.14Z") }
    val PlayerSliderMarker: ImageVector by lazy { icon("PlayerSliderMarker", 24f, 24f, 24f, "M 12 0L 0 24 24 24") }
    val Prev: ImageVector by lazy { icon("Prev", 24f, 24f, 24f, "M15.41,16.58L10.83,12L15.41,7.41L14,6L8,12L14,18L15.41,16.58Z") }
    val PrevChapter: ImageVector by lazy { icon("PrevChapter", 30f, 24f, 24f, "M6,18V6H8V18H6M9.5,12L18,6V18L9.5,12Z") }
    val PrevRange: ImageVector by lazy { icon("PrevRange", 24f, 24f, 24f, "M 18.82 21.16L 9.66 12 18.82 2.82 16 0 4 12 16 24 18.82 21.16Z") }
    val RotateLeft: ImageVector by lazy { icon("RotateLeft", 24f, 24f, 24f, "M13,4.07V1L8.45,5.55L13,10V6.09C15.84,6.57 18,9.03 18,12C18,14.97 15.84,17.43 13,17.91V19.93C16.95,19.44 20,16.08 20,12C20,7.92 16.95,4.56 13,4.07M7.1,18.32C8.26,19.22 9.61,19.76 11,19.93V17.9C10.13,17.75 9.29,17.41 8.54,16.87L7.1,18.32M6.09,13H4.07C4.24,14.39 4.79,15.73 5.69,16.89L7.1,15.47C6.58,14.72 6.23,13.88 6.09,13M7.11,8.53L5.7,7.11C4.8,8.27 4.24,9.61 4.07,11H6.09C6.23,10.13 6.58,9.28 7.11,8.53Z") }
    val RotateRight: ImageVector by lazy { icon("RotateRight", 24f, 24f, 24f, "M16.89,15.5L18.31,16.89C19.21,15.73 19.76,14.39 19.93,13H17.91C17.77,13.87 17.43,14.72 16.89,15.5M13,17.9V19.92C14.39,19.75 15.74,19.21 16.9,18.31L15.46,16.87C14.71,17.41 13.87,17.76 13,17.9M19.93,11C19.76,9.61 19.21,8.27 18.31,7.11L16.89,8.53C17.43,9.28 17.77,10.13 17.91,11M15.55,5.55L11,1V4.07C7.06,4.56 4,7.92 4,12C4,16.08 7.05,19.44 11,19.93V17.91C8.16,17.43 6,14.97 6,12C6,9.03 8.16,6.57 11,6.09V10L15.55,5.55Z") }
    val Save: ImageVector by lazy { icon("Save", 24f, 24f, 24f, "M15,9H5V5H15M12,19A3,3 0 0,1 9,16A3,3 0 0,1 12,13A3,3 0 0,1 15,16A3,3 0 0,1 12,19M17,3H5C3.89,3 3,3.9 3,5V19A2,2 0 0,0 5,21H19A2,2 0 0,0 21,19V7L17,3Z") }
    val SeekForwardL: ImageVector by lazy { icon("SeekForwardL", 40f, 24f, 24f, "M5,17L10,12L5,7V17Z M10,17L15,12L10,7V17 M15,17L20,12L15,7V17Z") }
    val SeekForwardM: ImageVector by lazy { icon("SeekForwardM", 40f, 24f, 24f, "M7.5,17 L12.5,12 L7.5,7V17M12.5,17L17.5,12L12.5,7V17Z") }
    val SeekForwardS: ImageVector by lazy { icon("SeekForwardS", 40f, 24f, 24f, "M10,17L15,12L10,7V17Z") }
    val SeekNext: ImageVector by lazy { icon("SeekNext", 24f, 24f, 24f, "M23,12L19,16V13H6.83C6.42,14.17 5.31,15 4,15A3,3 0 0,1 1,12A3,3 0 0,1 4,9C5.31,9 6.42,9.83 6.83,11H19V8L23,12Z") }
    val SeekPrev: ImageVector by lazy { icon("SeekPrev", 24f, 24f, 24f, "M1,12L5,16V13H17.17C17.58,14.17 18.69,15 20,15A3,3 0 0,0 23,12A3,3 0 0,0 20,9C18.69,9 17.58,9.83 17.17,11H5V8L1,12Z") }
    val Unlocked: ImageVector by lazy { icon("Unlocked", 24f, 24f, 24f, "M10 13C11.1 13 12 13.89 12 15C12 16.11 11.11 17 10 17S8 16.11 8 15 8.9 13 10 13M18 1C15.24 1 13 3.24 13 6V8H4C2.9 8 2 8.9 2 10V20C2 21.1 2.9 22 4 22H16C17.1 22 18 21.1 18 20V10C18 8.9 17.1 8 16 8H15V6C15 4.34 16.34 3 18 3S21 4.34 21 6V8H23V6C23 3.24 20.76 1 18 1M16 10V20H4V10H16Z") }
    val Volume: ImageVector by lazy { icon("Volume", 24f, 24f, 24f, "M 14 3.23V 5.29C 16.89 6.15 19 8.83 19 12 19 15.17 16.89 17.84 14 18.7V 20.77C 18 19.86 21 16.28 21 12 21 7.72 18 4.14 14 3.23M 16.5 12C 16.5 10.23 15.5 8.71 14 7.97V 16C 15.5 15.29 16.5 13.76 16.5 12M 3 9V 15H 7L 12 20V 4L 7 9H 3Z") }
    val VolumeMuted: ImageVector by lazy { icon("VolumeMuted", 24f, 24f, 24f, "M 12 4L 9.91 6.09 12 8.18M 4.27 3L 3 4.27 7.73 9H 3V 15H 7L 12 20V 13.27L 16.25 17.53C 15.58 18.04 14.83 18.46 14 18.7V 20.77C 15.38 20.45 16.63 19.82 17.68 18.96L 19.73 21 21 19.73 12 10.73M 19 12C 19 12.94 18.8 13.82 18.46 14.64L 19.97 16.15C 20.62 14.91 21 13.5 21 12 21 7.72 18 4.14 14 3.23V 5.29C 16.89 6.15 19 8.83 19 12M 16.5 12C 16.5 10.23 15.5 8.71 14 7.97V 10.18L 16.45 12.63C 16.5 12.43 16.5 12.21 16.5 12Z") }
}
