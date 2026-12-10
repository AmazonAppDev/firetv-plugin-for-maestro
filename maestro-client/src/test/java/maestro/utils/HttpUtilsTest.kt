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

package maestro.utils

import com.google.common.truth.Truth.assertThat
import maestro.utils.HttpUtils.toMultipartBody
import okhttp3.MultipartBody
import org.junit.jupiter.api.Test

internal class HttpUtilsTest {

    @Test
    internal fun `toMultipartBody should successfully parse a map containing a filePath along with mediaType`() {
        // Given
        val map = mapOf(
            "uploadType" to "import",
            "data" to (listOf(
                "filePath" to "testFilePath",
                "mediaType" to "text/csv"
            ))
        )

        // When
        val multipartBody = map.toMultipartBody()

        // Then
        assertThat(multipartBody.size).isEqualTo(2)
        assertThat(multipartBody.type).isEqualTo(MultipartBody.FORM)
    }

    @Test
    internal fun `toMultipartBody should successfully parse a map containing a filePath without mediaType`() {
        // Given
        val map = mapOf(
            "uploadType" to "import",
            "data" to (listOf(
                "filePath" to "testFilePath"
            ))
        )

        // When
        val multipartBody = map.toMultipartBody()

        // Then
        assertThat(multipartBody.size).isEqualTo(2)
        assertThat(multipartBody.type).isEqualTo(MultipartBody.FORM)
    }

    @Test
    internal fun `toMultipartBody should successfully parse a map without a filePath`() {
        // Given
        val map = mapOf(
            "data1" to "test1",
            "data2" to "test2",
            "data3" to "test3",
        )

        // When
        val multipartBody = map.toMultipartBody()

        // Then
        assertThat(multipartBody.size).isEqualTo(3)
        assertThat(multipartBody.type).isEqualTo(MultipartBody.FORM)
    }
}