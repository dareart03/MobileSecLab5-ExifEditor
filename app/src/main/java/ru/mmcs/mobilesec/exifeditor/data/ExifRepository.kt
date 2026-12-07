package ru.mmcs.mobilesec.exifeditor.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import ru.mmcs.mobilesec.exifeditor.util.MediaStoreUtils
import java.io.File
import java.io.IOException
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

object ExifRepository {

    const val DATE_PATTERN = "yyyy:MM:dd HH:mm:ss"

    private val dateShape = Regex("""\d{4}:\d{2}:\d{2} \d{2}:\d{2}:\d{2}""")

    fun isValidDate(value: String): Boolean {
        if (!dateShape.matches(value)) return false
        val format = SimpleDateFormat(DATE_PATTERN, Locale.US).apply { isLenient = false }
        return try {
            format.parse(value) != null
        } catch (e: ParseException) {
            false
        }
    }

    fun read(resolver: ContentResolver, uri: Uri): PhotoTags {
        resolver.openInputStream(MediaStoreUtils.originalUri(uri))?.use { input ->
            val exif = ExifInterface(input)
            return PhotoTags(
                dateTaken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
                latitude = readCoordinate(
                    exif,
                    ExifInterface.TAG_GPS_LATITUDE,
                    ExifInterface.TAG_GPS_LATITUDE_REF
                ),
                longitude = readCoordinate(
                    exif,
                    ExifInterface.TAG_GPS_LONGITUDE,
                    ExifInterface.TAG_GPS_LONGITUDE_REF
                ),
                make = exif.getAttribute(ExifInterface.TAG_MAKE),
                model = exif.getAttribute(ExifInterface.TAG_MODEL)
            )
        }
        throw IOException("Не удалось открыть изображение")
    }

    fun write(context: Context, uri: Uri, tags: PhotoTags) {
        val resolver = context.contentResolver
        val temp = File.createTempFile("exif_edit_", ".tmp", context.cacheDir)
        try {
            resolver.openInputStream(MediaStoreUtils.originalUri(uri))?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("Не удалось прочитать изображение")

            val exif = ExifInterface(temp.absolutePath)
            val date = tags.dateTaken?.trim().orEmpty()
            if (date.isEmpty()) {
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, null)
                exif.setAttribute(ExifInterface.TAG_DATETIME, null)
            } else {
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, date)
                exif.setAttribute(ExifInterface.TAG_DATETIME, date)
            }
            setOrRemove(exif, ExifInterface.TAG_MAKE, tags.make)
            setOrRemove(exif, ExifInterface.TAG_MODEL, tags.model)

            if (tags.latitude != null && tags.longitude != null) {
                exif.setLatLong(tags.latitude, tags.longitude)
            } else {
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, null)
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, null)
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, null)
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, null)
            }

            exif.saveAttributes()

            resolver.openOutputStream(uri, "wt")?.use { output ->
                temp.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IOException("Не удалось открыть файл для записи")
        } finally {
            temp.delete()
        }
    }

    private fun setOrRemove(exif: ExifInterface, tag: String, value: String?) {
        val trimmed = value?.trim()
        exif.setAttribute(tag, if (trimmed.isNullOrEmpty()) null else trimmed)
    }

    private fun readCoordinate(exif: ExifInterface, valueTag: String, refTag: String): Double? {
        val value = parseDms(exif.getAttribute(valueTag) ?: return null) ?: return null
        return when (exif.getAttribute(refTag)?.trim()?.uppercase(Locale.US)) {
            "S", "W" -> -value
            "N", "E" -> value
            null -> value
            else -> null
        }
    }

    private fun parseDms(raw: String): Double? {
        val parts = raw.split(',')
        if (parts.size < 3) return null
        var result = 0.0
        for (index in 0..2) {
            val pair = parts[index].trim().split('/')
            val numerator = pair.getOrNull(0)?.toDoubleOrNull() ?: return null
            val denominator = pair.getOrNull(1)?.toDoubleOrNull() ?: 1.0
            if (denominator == 0.0) return null
            result += (numerator / denominator) / when (index) {
                0 -> 1.0
                1 -> 60.0
                else -> 3600.0
            }
        }
        return result
    }
}
