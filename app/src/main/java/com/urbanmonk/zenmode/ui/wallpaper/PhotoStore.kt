package com.urbanmonk.zenmode.ui.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * Stores the user's own photo for use as a Zen background.
 *
 * The image is copied into app storage rather than referenced by its original
 * URI: a picker grant does not survive reboot, and the lock screen has to be
 * able to draw the background after a restart with no user interaction.
 *
 * Using the user's own gallery image also sidesteps the licensing problem
 * entirely. Bundled stock photography would need its rights documented per file,
 * and several stock licences specifically prohibit wallpaper apps because
 * redistributing the image *is* the product.
 */
object PhotoStore {

    private const val TAG = "PhotoStore"
    private const val FILE_NAME = "zen_wallpaper.jpg"

    // Generous enough for a 1440p panel; downsampling here keeps a 12 MP camera
    // shot from being decoded at full size on every lock-screen launch.
    private const val MAX_WIDTH = 1440
    private const val MAX_HEIGHT = 3120

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    fun exists(context: Context): Boolean = file(context).exists()

    /**
     * Last-modified time, or 0 when no photo is stored. Used as a cache key so
     * composables holding a decoded bitmap reload it when the user picks a new
     * image, without needing a change notification.
     */
    fun stamp(context: Context): Long = file(context).lastModified()

    /**
     * Decodes [uri], downsamples it and writes it to app storage.
     * Returns true on success.
     */
    fun save(context: Context, uri: Uri): Boolean {
        return try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            // ImageDecoder applies EXIF orientation for us; BitmapFactory does
            // not, and would land portrait photos on their side.
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                decoder.setTargetSampleSize(
                    sampleSizeFor(info.size.width, info.size.height)
                )
            }

            FileOutputStream(file(context)).use { out ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            decoded.recycle()
            true
        } catch (e: Exception) {
            // Picker URIs can fail for a lot of mundane reasons - revoked grant,
            // cloud photo not downloaded, unsupported format. None are worth
            // crashing a lock-screen app over.
            Log.w(TAG, "Could not import photo", e)
            false
        }
    }

    fun load(context: Context): Bitmap? {
        val f = file(context)
        if (!f.exists()) return null
        return try {
            BitmapFactory.decodeFile(f.absolutePath)
        } catch (e: Exception) {
            Log.w(TAG, "Could not decode stored photo", e)
            null
        }
    }

    fun clear(context: Context) {
        file(context).delete()
    }

    private fun sampleSizeFor(width: Int, height: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= MAX_WIDTH && h / 2 >= MAX_HEIGHT) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample
    }
}
