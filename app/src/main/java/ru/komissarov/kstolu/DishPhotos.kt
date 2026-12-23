package ru.komissarov.kstolu

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val MAX_SIDE = 960
private const val MAX_BYTES = 512 * 1024
internal class PreparedPhoto(val preview: Bitmap, val base64: String)

// Android 8 uses BitmapFactory, which does not apply the EXIF rotation itself.
private fun decodeLegacy(resolver: ContentResolver, uri: Uri): Bitmap {
    fun open() = resolver.openInputStream(uri) ?: throw IOException()
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, options) }
    val side = maxOf(options.outWidth, options.outHeight)
    require(side > 0)
    options.inJustDecodeBounds = false
    while (side / options.inSampleSize > 2 * MAX_SIDE) options.inSampleSize *= 2
    val original = open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException()
    val orientation = open().use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }
    val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(original.width, original.height))
    val matrix = Matrix().apply {
        setScale(scale, scale)
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(90f); postScale(1f, -1f) }
        }
    }
    return Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
}

internal suspend fun preparePhoto(resolver: ContentResolver, uri: Uri): PreparedPhoto = withContext(Dispatchers.IO) {
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val size = info.size
            val side = maxOf(size.width, size.height)
            if (side > MAX_SIDE) {
                val ratio = MAX_SIDE.toDouble() / side
                decoder.setTargetSize(maxOf(1, (size.width * ratio).toInt()), maxOf(1, (size.height * ratio).toInt()))
            }
        }
    } else decodeLegacy(resolver, uri)
    val output = ByteArrayOutputStream()
    for (quality in listOf(88, 75, 60, 45)) {
        output.reset()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) throw IOException()
        if (output.size() <= MAX_BYTES) break
    }
    require(output.size() <= MAX_BYTES)
    val bytes = output.toByteArray()
    val preview = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException()
    PreparedPhoto(preview, Base64.encodeToString(bytes, Base64.NO_WRAP))
}

private val photoCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

private suspend fun loadPhoto(key: String): Bitmap? = withContext(Dispatchers.IO) {
    photoCache.get(key)?.let { return@withContext it }
    val connection = URL(API_URL + "photos/" + key).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 4000
        connection.readTimeout = 8000
        if (connection.responseCode != 200) return@withContext null
        connection.inputStream.use { BitmapFactory.decodeStream(it) }?.also { photoCache.put(key, it) }
    } catch (_: IOException) {
        null
    } finally {
        connection.disconnect()
    }
}

@Composable
internal fun DishPhoto(dish: Dish, modifier: Modifier) {
    val photoKey = dish.photoKey
    if (photoKey == null) {
        Photo(dish.photo, modifier)
        return
    }
    var bitmap by remember(photoKey) { mutableStateOf(photoCache.get(photoKey)) }
    var failed by remember(photoKey) { mutableStateOf(false) }
    LaunchedEffect(photoKey, failed) {
        if (bitmap == null && !failed) {
            bitmap = loadPhoto(photoKey)
            failed = bitmap == null
        }
    }
    val image = bitmap
    val frame = modifier.clip(Round).background(Cream)
    if (image != null) {
        Image(image.asImageBitmap(), dish.name, frame, contentScale = ContentScale.Crop)
    } else {
        Box(frame, contentAlignment = Alignment.Center) {
            if (failed) TextButton(onClick = { failed = false }) { Text("Повторить") }
            else CircularProgressIndicator(Modifier.size(24.dp))
        }
    }
}
