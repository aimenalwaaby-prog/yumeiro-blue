package dev.asfakul.yumeiro.r28

import androidx.media3.ui.AspectRatioFrameLayout
import dev.asfakul.yumeiro.player.VideoRotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** R28 item 46: how each aspect choice is laid out (the drawn result is checked by GroupR28AspectDeviceTest). */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class GroupR28AspectTest {
    @Test fun originalAndTextureStretchAreLaidOutAsFit() {
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, VideoRotation.layoutMode(AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH))
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, VideoRotation.layoutMode(AspectRatioFrameLayout.RESIZE_MODE_FILL, textureView = true))
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FILL, VideoRotation.layoutMode(AspectRatioFrameLayout.RESIZE_MODE_FILL, textureView = false))
        // Crop on a TextureView is a view scale over the Fit-sized surface (one surface size in every mode)
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, VideoRotation.layoutMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, textureView = true))
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, VideoRotation.layoutMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, textureView = false))
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, VideoRotation.layoutMode(AspectRatioFrameLayout.RESIZE_MODE_FIT))
    }

    @Test fun fitSizeKeepsThePictureShapeInsideTheBox() {
        assertEquals(1013 to 608, VideoRotation.fitSize(320, 192, 1080, 608))
        assertEquals(1080 to 608, VideoRotation.fitSize(1920, 1080, 1080, 608))
        assertNull(VideoRotation.fitSize(0, 192, 1080, 608))
    }
}
