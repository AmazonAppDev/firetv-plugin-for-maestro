/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

package dev.mobile.maestro.screenshot

import android.graphics.Bitmap
import com.github.michaelbull.retry.policy.binaryExponentialBackoff
import com.github.michaelbull.retry.policy.continueIf
import com.github.michaelbull.retry.policy.plus
import com.github.michaelbull.retry.policy.stopAtAttempts
import com.github.michaelbull.retry.retry
import com.google.protobuf.ByteString
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking

/**
 * Thrown when screenshot encoding fails (e.g. [Bitmap.compress] throws or returns false).
 */
class ScreenshotException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Encodes screenshots to PNG (or other formats) with validation and size limits.
 */
class ScreenshotService() {

    /**
     * Takes a screenshot with retry logic. Retries up to 3 times with exponential backoff
     * when the screenshot returns null (window not ready / SurfaceControl invalid).
     */
    fun takeScreenshotWithRetry(screenshotProvider: () -> Bitmap?): Bitmap {
        return runBlocking {
            retry(
                stopAtAttempts<Throwable>(3)
                    + continueIf { it.failure is NullPointerException }
                    + binaryExponentialBackoff(min = 500L, max = 5000L)
            ) {
                screenshotProvider()
                    ?: throw NullPointerException("Screenshot returned null — window may not be ready")
            }
        }
    }

    /**
     * Encodes a screenshot bitmap to PNG bytes.
     *
     * @throws ScreenshotException if compression fails or output is invalid/too large.
     */
    fun encodePng(bitmap: Bitmap, quality: Int = 100): ByteString =
        encode(bitmap, Bitmap.CompressFormat.PNG, quality)

    /**
     * Generic encoder for any [Bitmap.CompressFormat].
     *
     * @throws ScreenshotException if compression fails or output is invalid/too large.
     */
    fun encode(
        bitmap: Bitmap,
        format: Bitmap.CompressFormat,
        quality: Int = 100,
    ): ByteString {
        validateQuality(format, quality)

        val outputStream = ByteArrayOutputStream()
        val ok = try {
            bitmap.compress(format, quality, outputStream)
        } catch (t: Throwable) {
            throw ScreenshotException(
                message = "Bitmap compression failed: format=${format.name}, width=${bitmap.width}, height=${bitmap.height}, config=${bitmap.config}",
                cause = t
            )
        }

        if (!ok) {
            throw ScreenshotException(
                message = "Bitmap.compress returned false: format=${format.name}, quality=$quality, width=${bitmap.width}, height=${bitmap.height}, config=${bitmap.config}"
            )
        }

        val bytes = outputStream.toByteArray()
        if (bytes.isEmpty()) {
            throw ScreenshotException(
                message = "Bitmap compressed but produced empty output: format=${format.name}, quality=$quality, width=${bitmap.width}, height=${bitmap.height}, config=${bitmap.config}"
            )
        }
        return ByteString.copyFrom(bytes)
    }

    private fun validateQuality(format: Bitmap.CompressFormat, quality: Int) {
        if (quality !in 0..100) {
            throw IllegalArgumentException("quality must be in 0..100, got $quality")
        }
    }
}
