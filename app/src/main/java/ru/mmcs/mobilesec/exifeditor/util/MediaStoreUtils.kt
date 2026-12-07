package ru.mmcs.mobilesec.exifeditor.util

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import android.webkit.MimeTypeMap
import java.io.IOException

data class ImageEntry(val uri: Uri, val displayName: String)

object MediaStoreUtils {

    /**
     * Без ACCESS_MEDIA_LOCATION MediaProvider вырезает GPS-теги из потока.
     * setRequireOriginal просит отдать исходный файл без редактирования метаданных.
     */
    fun originalUri(uri: Uri): Uri = try {
        MediaStore.setRequireOriginal(uri)
    } catch (e: Exception) {
        uri
    }

    fun queryImages(resolver: ContentResolver): List<ImageEntry> {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        val images = mutableListOf<ImageEntry>()
        resolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                images += ImageEntry(uri, cursor.getString(nameColumn).orEmpty())
            }
        }
        return images
    }

    fun importImage(resolver: ContentResolver, source: Uri): Uri {
        val mimeType = resolver.getType(source) ?: "image/jpeg"
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "exif_${System.currentTimeMillis()}.$extension")
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ExifEditor")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val target = resolver.insert(collection, values)
            ?: throw IOException("MediaStore не смог создать файл")

        try {
            resolver.openInputStream(originalUri(source))?.use { input ->
                resolver.openOutputStream(target)?.use { output ->
                    input.copyTo(output)
                }
            } ?: throw IOException("Не удалось прочитать выбранное изображение")

            val finished = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(target, finished, null, null)
            return target
        } catch (e: Exception) {
            runCatching { resolver.delete(target, null, null) }
            throw e
        }
    }

    fun decodeBitmap(resolver: ContentResolver, uri: Uri, maxSize: Int = 2048): Bitmap {
        val source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val largest = maxOf(width, height)
            if (largest > maxSize) {
                val scale = maxSize.toFloat() / largest
                decoder.setTargetSize(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1)
                )
            }
        }
    }

    fun displayName(resolver: ContentResolver, uri: Uri): String? {
        resolver.query(
            uri,
            arrayOf(MediaStore.Images.Media.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
        return null
    }

    fun loadThumbnail(resolver: ContentResolver, uri: Uri, size: Int = 360): Bitmap? =
        try {
            resolver.loadThumbnail(uri, Size(size, size), null)
        } catch (e: Exception) {
            null
        }
}
