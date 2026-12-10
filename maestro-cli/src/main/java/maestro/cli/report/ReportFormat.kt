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

package maestro.cli.report

import picocli.CommandLine

enum class ReportFormat(
    val fileExtension: String?,
    private val displayName: String? = null
) {

    JUNIT(".xml"),
    HTML(".html"),
    HTML_DETAILED(".html", "HTML-DETAILED"),
    NOOP(null);

    override fun toString(): String {
        return displayName ?: name
    }

    class Converter : CommandLine.ITypeConverter<ReportFormat> {
        override fun convert(value: String): ReportFormat {
            // Try to match by display name first, then by enum name
            return values().find {
                it.toString().equals(value, ignoreCase = true) ||
                it.name.equals(value, ignoreCase = true)
            } ?: throw IllegalArgumentException("Invalid format: $value. Valid options are: ${values().joinToString()}")
        }
    }
}