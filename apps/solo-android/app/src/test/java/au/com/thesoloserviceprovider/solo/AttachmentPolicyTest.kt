package au.com.thesoloserviceprovider.solo

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentPolicyTest {
  @Test fun onByDefaultFrom190() {
    // Job photos ship in 1.9.0; -PSOLO_ATTACHMENTS=false builds without them.
    assertTrue(BuildConfig.ATTACHMENTS_ENABLED)
  }

  @Test fun photosOnly() {
    assertNull(AttachmentPolicy.problem("image/jpeg", 1000))
    assertNull(AttachmentPolicy.problem("image/heic", 1000))
    assertEquals("Attach a photo.", AttachmentPolicy.problem("application/pdf", 1000))
    assertNotNull(AttachmentPolicy.problem("application/zip", 1000))
    assertNotNull(AttachmentPolicy.problem(null, 1000))
  }

  @Test fun upToTwentyMegabytes() {
    assertNull(AttachmentPolicy.problem("image/png", AttachmentPolicy.MAX_BYTES))
    assertEquals("That photo is over 20 MB. Choose a smaller one.", AttachmentPolicy.problem("image/png", AttachmentPolicy.MAX_BYTES + 1))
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

  @Test fun photosShrinkToAtMost1280OnTheLongestSide() {
    assertEquals(1280 to 960, PhotoShrinker.fit(4000, 3000))
    assertEquals(720 to 1280, PhotoShrinker.fit(2250, 4000))
    assertEquals(800 to 600, PhotoShrinker.fit(800, 600))
    // Decoding steps down by powers of two but never below the target size.
    assertEquals(2, PhotoShrinker.sampleSize(4000, 3000))
    assertEquals(1, PhotoShrinker.sampleSize(2000, 1500))
    assertEquals(4, PhotoShrinker.sampleSize(8000, 6000))
  }

  @Test fun cameraPhotosAreTurnedUpright() {
    assertEquals(90, PhotoShrinker.rotation(ExifInterface.ORIENTATION_ROTATE_90))
    assertEquals(180, PhotoShrinker.rotation(ExifInterface.ORIENTATION_ROTATE_180))
    assertEquals(270, PhotoShrinker.rotation(ExifInterface.ORIENTATION_ROTATE_270))
    assertEquals(0, PhotoShrinker.rotation(ExifInterface.ORIENTATION_NORMAL))
  }
}
