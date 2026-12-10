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

package maestro.cli.util

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.request
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File

object FileDownloader {

    fun downloadFile(
        url: String,
        destination: File
    ): Flow<DownloadResult> {
        val httpClient = HttpClient(CIO)
        return flow {
            with(httpClient) {
                val response = request {
                    url(url)
                    method = HttpMethod.Get
                }.call.response

                val contentLength = response.contentLength()
                    ?: error("Content length is null")

                val data = ByteArray(contentLength.toInt())

                val bodyChannel = response.bodyAsChannel()

                var offset = 0
                do {
                    val currentRead = bodyChannel
                        .readAvailable(data, offset, data.size)

                    offset += currentRead
                    val progress = offset / data.size.toFloat()
                    emit(DownloadResult.Progress(progress))
                } while (currentRead > 0)

                if (response.status.isSuccess()) {
                    destination.writeBytes(data)
                    emit(DownloadResult.Success)
                } else {
                    emit(DownloadResult.Error("Network error. Response code: ${response.status}"))
                }
            }
        }
    }

    sealed class DownloadResult {

        object Success : DownloadResult()

        data class Error(val message: String, val cause: Exception? = null) : DownloadResult()

        data class Progress(
            val progress: Float
        ) : DownloadResult()
    }

}