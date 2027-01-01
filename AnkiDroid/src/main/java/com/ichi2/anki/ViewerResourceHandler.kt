// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.ichi2.anki.common.annotations.NeedsTest
import com.ichi2.anki.common.storage.CollectionHelper
import com.ichi2.anki.pages.PostRequestBridge
import com.ichi2.anki.previewer.isBlockedThirdPartyDebugConsoleUrl
import com.ichi2.utils.AssetHelper.guessMimeType
import com.ichi2.utils.withFileNameSafe
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream

private const val RANGE_HEADER = "Range"
private const val MATHJAX_PATH_PREFIX = "/_anki/js/vendor/mathjax/"
private val CACHE_HEADERS = mapOf("Cache-Control" to "private, max-age=3600")

class ViewerResourceHandler(
    context: Context,
    private val debugConsoleMode: String? = null,
) {
    private val appCtx = context.applicationContext
    private val assetManager = appCtx.assets
    private val mediaDir by lazy { CollectionHelper.getMediaDirectory(appCtx) }
    private val mediaPrefix by lazy { runCatching { mediaDir.canonicalPath + File.separator }.getOrNull() }

    fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        val path = url.path

        if (request.method != "GET" || path == null) {
            return null
        }
        if (path == "/favicon.ico") {
            return WebResourceResponse(null, null, ByteArrayInputStream(ByteArray(0)))
        }
        if (debugConsoleMode != null &&
            (path.contains("vconsole", ignoreCase = true) || path.contains("eruda", ignoreCase = true)) &&
            isBlockedThirdPartyDebugConsoleUrl(url.toString(), debugConsoleMode)
        ) {
            return WebResourceResponse("application/javascript", "UTF-8", ByteArrayInputStream(ByteArray(0)))
        }

        try {
            if (path == "/_anki/js/mathjax.js") {
                return WebResourceResponse(guessMimeType(path), null, assetManager.open("backend/js/mathjax.js"))
            }
            if (path.startsWith(MATHJAX_PATH_PREFIX)) {
                // Asset names use forward slashes, including when tests run on Windows.
                val mathjaxAssetPath = "backend/js/vendor/mathjax/${path.removePrefix(MATHJAX_PATH_PREFIX)}"
                val inputStream = assetManager.open(mathjaxAssetPath)
                return WebResourceResponse(guessMimeType(path), null, inputStream)
            }

            if (url.host != PostRequestBridge.HOST) return null
            val file =
                mediaPrefix?.let { p ->
                    File(mediaDir, path).also { if (!it.canonicalPath.startsWith(p)) throw SecurityException("Path traversal detected") }
                } ?: mediaDir.withFileNameSafe(path)
            if (!file.exists()) {
                return null
            }
            request.requestHeaders[RANGE_HEADER]?.let { range ->
                return handlePartialContent(file, range)
            }
            return WebResourceResponse(guessMimeType(path), null, 200, "OK", CACHE_HEADERS, BufferedInputStream(FileInputStream(file)))
        } catch (e: SecurityException) {
            Timber.w("Path traversal attempt blocked")
            return null
        } catch (e: Exception) {
            Timber.d("File not found")
            return null
        }
    }

    @NeedsTest("seeking audio - 16513")
    private fun handlePartialContent(
        file: File,
        range: String,
    ): WebResourceResponse {
        val rangeHeader = RangeHeader.from(range, defaultEnd = file.length() - 1)

        val mimeType = guessMimeType(file.path)
        val (start, end) = rangeHeader
        val responseHeaders =
            mapOf(
                "Content-Range" to "bytes $start-$end/${file.length()}",
                "Accept-Ranges" to "bytes",
            )
        // WARN: WebResourceResponse appears to handle truncating the stream internally

        // sending a truncated stream caused:
        // -> `net::ERR_FAILED`

        // returning a 'full' input stream with the provided header
        // returns a 'correct' Content-Length (example below)
        //
        // Content-Range: bytes 2916352-2931180/2931181
        // Content-Length: 14829
        // The above needs more investigation
        val fileStream = FileInputStream(file)
        return WebResourceResponse(
            mimeType,
            null,
            206,
            "Partial Content",
            responseHeaders,
            fileStream,
        )
    }
}

/**
 * Handles the "range" header in a HTTP Request
 */
data class RangeHeader(
    val start: Long,
    val end: Long,
) {
    companion object {
        fun from(
            range: String,
            defaultEnd: Long,
        ): RangeHeader {
            val numbers = range.substring("bytes=".length).split('-')
            val unspecifiedEnd = numbers.getOrNull(1).isNullOrEmpty()
            return RangeHeader(
                start = numbers[0].toLong(),
                end = if (unspecifiedEnd) defaultEnd else numbers[1].toLong(),
            )
        }
    }
}
