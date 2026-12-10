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

package maestro.orchestra.validation

import com.dd.plist.NSDictionary
import com.dd.plist.PropertyListParser
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import maestro.device.Platform
import net.dongliu.apk.parser.ApkFile
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

object AppMetadataAnalyzer {

    fun validateAppFile(file: File): AppMetadata? {
        getWebMetadata(file)?.let {
            return it
        }
        getIosAppMetadata(file)?.let {
            require(it.platformName == "iphonesimulator") {
                "App build target '${it.platformName}' not supported, set build target to 'iphonesimulator'"
            }
            return it
        }
        getAndroidAppMetadata(file)?.let {
            require(it.supportedArchitectures.isEmpty() || "arm64-v8a" in it.supportedArchitectures) {
                "APK does not support arm64-v8a architecture. Found: ${it.supportedArchitectures}"
            }
            return it
        }
        return null
    }

    private val watchInfoBundleRegex = Regex(".*/Watch/.+\\.app/Info\\.plist$", RegexOption.IGNORE_CASE)

    fun getIosAppMetadata(appFile: File): IosAppMetadata? {
        try {
            val zipFile = ZipFile(appFile)
            val entries = zipFile.entries()
            var bestEntry: ZipEntry? = null
            var bestDepth = Int.MAX_VALUE
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val isWatch = watchInfoBundleRegex.matches(entry.name)
                if (!isWatch && entry.name.lowercase().endsWith(".app/info.plist")) {
                    val depth = entry.name.split("/").size
                    if (depth < bestDepth) { bestEntry = entry; bestDepth = depth }
                }
            }
            if (bestEntry != null) {
                zipFile.getInputStream(bestEntry).use { input ->
                    val root = PropertyListParser.parse(input) as NSDictionary
                    val name = root.objectForKey("CFBundleName")?.toString()
                        ?: root.objectForKey("CFBundleDisplayName")?.toString()
                        ?: throw NullPointerException("Unable to find app name")
                    return IosAppMetadata(
                        name = name,
                        bundleId = root.objectForKey("CFBundleIdentifier")?.toString()
                            ?: throw NullPointerException("Unable to find bundleId"),
                        platformName = root.objectForKey("DTPlatformName")?.toString()
                            ?: throw NullPointerException("Unable to find DTPlatformName"),
                        minimumOSVersion = root.objectForKey("MinimumOSVersion")?.toString()
                            ?: throw NullPointerException("Unable to find MinimumOSVersion"),
                        appVersion = root.objectForKey("CFBundleShortVersionString")?.toString() ?: "",
                        bundleVersion = root.objectForKey("CFBundleVersion")?.toString() ?: "",
                    )
                }
            }
        } catch (_: IOException) {
            return null
        }
        return null
    }

    fun getAndroidAppMetadata(appFile: File): AndroidAppMetadata? {
        try {
            ApkFile(appFile).use { apk ->
                val meta = apk.apkMeta
                val archs = try {
                    ZipFile(appFile).use { zip ->
                        zip.entries().asSequence()
                            .map { it.name }
                            .filter { it.startsWith("lib/") && it.count { c -> c == '/' } == 2 }
                            .map { it.substringAfter("lib/").substringBefore("/") }
                            .distinct().toList()
                    }
                } catch (_: Exception) { emptyList() }
                return AndroidAppMetadata(
                    name = meta.name ?: "",
                    packageId = meta.packageName,
                    supportedArchitectures = archs,
                    versionName = meta.versionName ?: "",
                    versionCode = meta.versionCode ?: 0L,
                )
            }
        } catch (_: IOException) {
            return null
        }
    }

    fun getWebMetadata(appFile: File): WebAppMetadata? {
        return try {
            jacksonObjectMapper().readValue<WebAppMetadata>(appFile)
        } catch (_: IOException) { null }
    }
}

sealed class AppMetadata(
    open val name: String,
    val appIdentifier: String,
    val platform: Platform,
    val internalVersion: String,
    val version: String,
)

data class IosAppMetadata(
    override val name: String,
    val bundleId: String,
    val platformName: String,
    val minimumOSVersion: String,
    val appVersion: String,
    val bundleVersion: String,
) : AppMetadata(
    name = name,
    appIdentifier = bundleId,
    platform = Platform.IOS,
    internalVersion = bundleVersion,
    version = appVersion,
)

data class AndroidAppMetadata(
    override val name: String,
    val packageId: String,
    val supportedArchitectures: List<String>,
    val versionName: String,
    val versionCode: Long,
) : AppMetadata(
    name = name,
    appIdentifier = packageId,
    platform = Platform.ANDROID,
    internalVersion = versionCode.toString(),
    version = versionName,
)

data class WebAppMetadata(
    val url: String,
) : AppMetadata(
    name = url,
    appIdentifier = url,
    platform = Platform.WEB,
    internalVersion = "",
    version = "",
)
