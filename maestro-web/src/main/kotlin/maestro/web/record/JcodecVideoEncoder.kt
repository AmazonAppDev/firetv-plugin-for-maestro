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

package maestro.web.record

import okio.Sink
import okio.buffer
import okio.source
import org.jcodec.api.SequenceEncoder
import org.jcodec.scale.AWTUtil
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO

class JcodecVideoEncoder : VideoEncoder {

    private lateinit var sequenceEncoder: SequenceEncoder
    private lateinit var tempFile: File
    private lateinit var out: Sink

    override fun start(out: Sink) {
        tempFile = File.createTempFile("maestro_jcodec", ".mp4")

        sequenceEncoder = SequenceEncoder.create2997Fps(tempFile)

        this.out = out
    }

    override fun encodeFrame(frame: ByteArray) {
        val image = ByteArrayInputStream(frame).use { ImageIO.read(it) }

        val picture = AWTUtil.fromBufferedImageRGB(image)

        sequenceEncoder.encodeNativeFrame(picture)
    }

    override fun close() {
        sequenceEncoder.finish()

        try {
            out.buffer().use {
                it.writeAll(tempFile.source().buffer())
            }
        } finally {
            tempFile.delete()
        }
    }

}