package io.github.toyota32k.lib.player.model

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import io.github.toyota32k.lib.player.model.BasicPlayerModel.Companion.logger
import io.github.toyota32k.utils.android.RefBitmap
import io.github.toyota32k.utils.android.RefBitmap.Companion.toRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.floor
import kotlin.math.sqrt

object PhotoDecoder {
    /**
     * デコード後の Bitmap の最大ピクセル数のデフォルト値。
     * Canvas に描画できる Bitmap は最大 100MB (RecordingCanvas.MAX_BITMAP_SIZE) なので、
     * ARGB_8888 (4byte/pixel) で余裕をもって 64MB 以内に収まるよう 16M pixels とする。
     */
    const val DEFAULT_MAX_PIXELS = 16 * 1024 * 1024

    /**
     * @param maxPixels デコード後の Bitmap の最大ピクセル数（幅×高さ）。これを超える画像はアスペクト比を保って縮小される。
     */
    suspend fun decodeBitmap(context: Context, uri: Uri, maxPixels: Int = DEFAULT_MAX_PIXELS): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE  // ハードウェア Bitmap は scale/crop の後処理に向かないため
                    limitTargetSize(decoder, info, maxPixels)
                }
            } else {
                decodeBitmapLegacy(context, uri, maxPixels)
            }
        } catch (e: Throwable) {
            logger.error(e)
            null
        }
    }

    /**
     * メモリ上の画像データ（OkHttp などで取得したもの）をデコードする。
     * bytes はデコード完了まで変更しないこと。
     */
    suspend fun decodeBitmap(bytes: ByteArray, maxPixels: Int = DEFAULT_MAX_PIXELS): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    limitTargetSize(decoder, info, maxPixels)
                }
            } else {
                decodeBitmapLegacy(bytes, maxPixels)
            }
        } catch (e: Throwable) {
            logger.error(e)
            null
        }
    }

    /**
     * InputStream から読み込んでデコードする。stream は全体をメモリに読み込んだ後に close される。
     */
    suspend fun decodeBitmap(stream: InputStream, maxPixels: Int = DEFAULT_MAX_PIXELS): Bitmap? {
        val bytes = try {
            withContext(Dispatchers.IO) { stream.use { it.readBytes() } }
        } catch (e: Throwable) {
            logger.error(e)
            return null
        }
        return decodeBitmap(bytes, maxPixels)
    }

    /**
     * width x height が maxPixels を超える場合の縮小率 (0 < scale <= 1)
     */
    private fun scaleToFit(width: Int, height: Int, maxPixels: Int): Double {
        val pixels = width.toLong() * height.toLong()
        if (maxPixels <= 0 || pixels <= maxPixels) return 1.0
        return sqrt(maxPixels.toDouble() / pixels.toDouble())
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun limitTargetSize(decoder: ImageDecoder, info: ImageDecoder.ImageInfo, maxPixels: Int) {
        val width = info.size.width
        val height = info.size.height
        val scale = scaleToFit(width, height, maxPixels)
        if (scale < 1.0) {
            decoder.setTargetSize(
                floor(width * scale).toInt().coerceAtLeast(1),
                floor(height * scale).toInt().coerceAtLeast(1))
        }
    }

    /**
     * BitmapFactory 用: maxPixels 以下に近づく最大の 2 のべき乗 inSampleSize を求める（超過分は shrinkToFit で縮小）
     */
    private fun calcSampleSize(width: Int, height: Int, maxPixels: Int): Int {
        if (width <= 0 || height <= 0 || maxPixels <= 0) return 1
        var sampleSize = 1
        while ((width.toLong() / (sampleSize * 2)) * (height.toLong() / (sampleSize * 2)) >= maxPixels) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun shrinkToFit(bitmap: Bitmap, maxPixels: Int): Bitmap {
        val scale = scaleToFit(bitmap.width, bitmap.height, maxPixels)
        if (scale >= 1.0) return bitmap
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            floor(bitmap.width * scale).toInt().coerceAtLeast(1),
            floor(bitmap.height * scale).toInt().coerceAtLeast(1),
            true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    // API 26-27: BitmapFactory でデコードし、EXIF の向きを自前で適用する
    private fun decodeBitmapLegacy(context: Context, uri: Uri, maxPixels: Int): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = calcSampleSize(bounds.outWidth, bounds.outHeight, maxPixels) }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?.let { shrinkToFit(it, maxPixels) } ?: return null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        return applyOrientation(bitmap, orientation)
    }

    private fun decodeBitmapLegacy(bytes: ByteArray, maxPixels: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = calcSampleSize(bounds.outWidth, bounds.outHeight, maxPixels) }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?.let { shrinkToFit(it, maxPixels) } ?: return null
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        return applyOrientation(bitmap, orientation)
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f); matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f); matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }
}

