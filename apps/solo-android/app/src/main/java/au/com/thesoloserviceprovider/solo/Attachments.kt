package au.com.thesoloserviceprovider.solo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

/** Switches for features that need the server's help. */
object FeatureFlags {
  /**
   * Job photos in the message box (SOLO AI Pro). ON from 1.9.0. The server takes them only
   * while SOLO_PHOTOS_ENABLED is set; otherwise it answers "photos_disabled" and the message
   * shows that error. -PSOLO_ATTACHMENTS=false builds the app without the button. Tests may
   * override it.
   */
  @Volatile var attachments: Boolean = BuildConfig.ATTACHMENTS_ENABLED
}

/** A photo chosen for the next message. Only its details are kept here, never its contents. */
data class Attachment(val uri: String, val name: String, val mimeType: String, val sizeBytes: Long) {
  val isImage: Boolean get() = mimeType.startsWith("image/")
}

object AttachmentPolicy {
  /** 20 MB: larger than any phone camera photo. The app shrinks it before sending. */
  const val MAX_BYTES = 20L * 1024 * 1024

  /** Why this file can't be attached, or null when it can. */
  fun problem(mimeType: String?, sizeBytes: Long): String? = when {
    mimeType == null -> "SOLO can't tell what kind of file that is."
    !mimeType.startsWith("image/") -> "Attach a photo."
    sizeBytes > MAX_BYTES -> "That photo is over 20 MB. Choose a smaller one."
    else -> null
  }

  /** "photo.jpg · 1.2 MB" */
  fun label(a: Attachment): String = a.name + " · " + size(a.sizeBytes)

  fun size(bytes: Long): String = when {
    bytes < 0 -> "size unknown"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${(bytes + 512) / 1024} KB"
    else -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
  }
}

/** Shrinks a photo on the phone before it is sent: longest side 1280 px, JPEG. */
object PhotoShrinker {
  const val MAX_SIDE = 1280
  private val QUALITIES = intArrayOf(82, 70, 55)

  /** The largest power-of-two step down that still leaves the longest side at least [max]. */
  fun sampleSize(width: Int, height: Int, max: Int = MAX_SIDE): Int {
    var sample = 1
    while (maxOf(width, height) / (sample * 2) >= max) sample *= 2
    return sample
  }

  /** The size that fits within [max] on its longest side, keeping the shape. */
  fun fit(width: Int, height: Int, max: Int = MAX_SIDE): Pair<Int, Int> {
    val longest = maxOf(width, height)
    if (longest <= max) return width to height
    val scale = max.toDouble() / longest
    return maxOf(1, Math.round(width * scale).toInt()) to maxOf(1, Math.round(height * scale).toInt())
  }

  /** Degrees to turn a photo upright from its EXIF orientation (mirrored photos are left as they are). */
  fun rotation(orientation: Int): Int = when (orientation) {
    ExifInterface.ORIENTATION_ROTATE_90 -> 90
    ExifInterface.ORIENTATION_ROTATE_180 -> 180
    ExifInterface.ORIENTATION_ROTATE_270 -> 270
    else -> 0
  }

  /** Reads, turns upright, shrinks and encodes the photo, or returns null if it can't be read. */
  fun shrink(context: Context, uri: Uri): Conversation.Photo? = try {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else {
      val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
      val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
      if (decoded == null) null else {
        val (w, h) = fit(decoded.width, decoded.height)
        var bitmap = if (w != decoded.width || h != decoded.height) Bitmap.createScaledBitmap(decoded, w, h, true) else decoded
        val degrees = try {
          resolver.openInputStream(uri)?.use {
            rotation(ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL))
          } ?: 0
        } catch (e: Exception) { 0 }
        if (degrees != 0) {
          bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
        }
        var photo: Conversation.Photo? = null
        for (quality in QUALITIES) {
          val out = ByteArrayOutputStream()
          bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
          val data = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
          if (data.length <= Conversation.Photo.MAX_BASE64_CHARS) { photo = Conversation.Photo("image/jpeg", data); break }
        }
        photo
      }
    }
  } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
}
