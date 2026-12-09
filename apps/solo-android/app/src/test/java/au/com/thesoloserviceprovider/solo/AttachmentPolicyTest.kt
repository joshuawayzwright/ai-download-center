package au.com.thesoloserviceprovider.solo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentPolicyTest {
  @Test fun offByDefault() {
    // Release builds always have attachments off; debug builds only with -PSOLO_ATTACHMENTS=true.
    assertFalse(BuildConfig.ATTACHMENTS_ENABLED)
  }

  @Test fun photosPdfsAndTextOnly() {
    assertNull(AttachmentPolicy.problem("image/jpeg", 1000))
    assertNull(AttachmentPolicy.problem("application/pdf", 1000))
    assertNull(AttachmentPolicy.problem("text/plain", 1000))
    assertNotNull(AttachmentPolicy.problem("application/zip", 1000))
    assertNotNull(AttachmentPolicy.problem(null, 1000))
  }

  @Test fun upToTenMegabytes() {
    assertNull(AttachmentPolicy.problem("image/png", AttachmentPolicy.MAX_BYTES))
    assertEquals("That file is over 10 MB. Choose a smaller one.", AttachmentPolicy.problem("image/png", AttachmentPolicy.MAX_BYTES + 1))
  }

  @Test fun labels() {
    assertEquals("500 B", AttachmentPolicy.size(500))
    assertEquals("2 KB", AttachmentPolicy.size(2048))
    assertEquals("1.5 MB", AttachmentPolicy.size(1572864))
    assertEquals("size unknown", AttachmentPolicy.size(-1))
    val a = Attachment("content://x/1", "photo.jpg", "image/jpeg", 2048)
    assertTrue(a.isImage)
    assertEquals("photo.jpg · 2 KB", AttachmentPolicy.label(a))
  }
}
