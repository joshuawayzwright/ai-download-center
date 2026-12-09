package au.com.thesoloserviceprovider.solo

/**
 * Features that are built but switched off. Each one needs work outside the app before it can
 * be switched on; see the 1.8.0 pull request.
 */
object FeatureFlags {
  /**
   * Photo and file attachments in the message box. OFF: the SOLO server doesn't accept
   * attachments yet, and reading photos needs a paid vision model. Turn on only for a test
   * build (-PSOLO_ATTACHMENTS=true) once the server supports them. Tests may override it.
   */
  @Volatile var attachments: Boolean = BuildConfig.ATTACHMENTS_ENABLED
}

/** A photo or file chosen for the next message. Only its details are kept, never its contents. */
data class Attachment(val uri: String, val name: String, val mimeType: String, val sizeBytes: Long) {
  val isImage: Boolean get() = mimeType.startsWith("image/")
}

object AttachmentPolicy {
  /** 10 MB, the largest file the server would be asked to take. */
  const val MAX_BYTES = 10L * 1024 * 1024
  /** Photos, PDFs and plain text: what a future server could read. */
  val DOCUMENT_TYPES = arrayOf("image/*", "application/pdf", "text/plain")

  /** Why this file can't be attached, or null when it can. */
  fun problem(mimeType: String?, sizeBytes: Long): String? = when {
    mimeType == null -> "SOLO can't tell what kind of file that is."
    !(mimeType.startsWith("image/") || mimeType == "application/pdf" || mimeType == "text/plain") ->
      "Attach a photo, a PDF or a text file."
    sizeBytes > MAX_BYTES -> "That file is over 10 MB. Choose a smaller one."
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
