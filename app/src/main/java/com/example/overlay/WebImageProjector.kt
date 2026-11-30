package com.example.overlay

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class WebImageProjectionResult(
    val bitmap: Bitmap?,
    val resolvedTitle: String,
    val sourceUrl: String? = null,
    val errorMessage: String? = null
)

object WebImageProjector {

    private const val USER_AGENT = "aaZar-Android-Assistant/1.0"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val MAX_IMAGE_BYTES = 6 * 1024 * 1024
    private const val MAX_DIM_PX = 960

    suspend fun fetchImageForProjection(rawQueryOrUrl: String): WebImageProjectionResult =
        withContext(Dispatchers.IO) {
            val cleaned = rawQueryOrUrl.trim()
            if (cleaned.isBlank()) {
                return@withContext WebImageProjectionResult(
                    bitmap = null,
                    resolvedTitle = "Projektion",
                    errorMessage = "Kein Bildthema und keine URL angegeben."
                )
            }

            if (cleaned.startsWith("https://", ignoreCase = true) ||
                cleaned.startsWith("http://", ignoreCase = true)
            ) {
                return@withContext downloadAndDecodeUrl(cleaned, cleaned)
            }

            val searchTerms = cleanSearchPhrase(cleaned)
            val resolvedUrl = resolveImageUrlFromWeb(searchTerms)
                ?: return@withContext WebImageProjectionResult(
                    bitmap = null,
                    resolvedTitle = searchTerms,
                    errorMessage = "Kein passendes öffentliches Bild im Netz für „$searchTerms“ gefunden."
                )

            downloadAndDecodeUrl(resolvedUrl, searchTerms)
        }

    fun cleanSearchPhrase(raw: String): String {
        var result = raw.trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .removeSurrounding("„", "“")
        val prefixes = listOf(
            "ein bild von ",
            "ein foto von ",
            "bild von ",
            "foto von ",
            "bilder von ",
            "einem ",
            "einer ",
            "einen ",
            "eine ",
            "ein ",
            "der ",
            "die ",
            "das ",
            "den "
        )
        var changed = true
        while (changed) {
            changed = false
            val lower = result.lowercase(Locale.GERMAN)
            for (prefix in prefixes) {
                if (lower.startsWith(prefix)) {
                    result = result.substring(prefix.length).trim()
                    changed = true
                    break
                }
            }
        }
        val suffixes = listOf(
            " aus dem netz",
            " aus dem internet",
            " vom internet",
            " auf meinen bildschirm",
            " auf den bildschirm",
            " auf dem bildschirm"
        )
        for (suffix in suffixes) {
            if (result.lowercase(Locale.GERMAN).endsWith(suffix)) {
                result = result.dropLast(suffix.length).trim()
            }
        }
        return result.ifBlank { raw.trim() }
    }

    private fun resolveImageUrlFromWeb(query: String): String? {
        val encoded = URLEncoder.encode(query, "UTF-8")

        // 1. German Wikipedia REST summary (handles German terms directly & returns high-res thumbnail)
        val deSummary = fetchText("https://de.wikipedia.org/api/rest_v1/page/summary/${encoded.replace("+", "%20")}")
        extractWikipediaImage(deSummary)?.let { return it }

        // 2. German Wikipedia search generator
        val deSearch = fetchText(
            "https://de.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$encoded&gsrlimit=4&prop=pageimages&pithumbsize=900&format=json"
        )
        extractSearchThumbnail(deSearch)?.let { return it }

        // 3. English Wikipedia REST summary fallback
        val enSummary = fetchText("https://en.wikipedia.org/api/rest_v1/page/summary/${encoded.replace("+", "%20")}")
        extractWikipediaImage(enSummary)?.let { return it }

        // 4. Wikimedia Commons file search fallback
        val commonsSearch = fetchText(
            "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=6&prop=imageinfo&iiprop=url|mime&iiurlwidth=900&format=json"
        )
        extractCommonsImage(commonsSearch)?.let { return it }

        return null
    }

    private fun extractWikipediaImage(jsonStr: String?): String? {
        if (jsonStr.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(jsonStr)
            obj.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.startsWith("https://") }
                ?: obj.optJSONObject("originalimage")?.optString("source")?.takeIf { it.startsWith("https://") }
        }.getOrNull()
    }

    private fun extractSearchThumbnail(jsonStr: String?): String? {
        if (jsonStr.isNullOrBlank()) return null
        return runCatching {
            val pages = JSONObject(jsonStr).optJSONObject("query")?.optJSONObject("pages") ?: return@runCatching null
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val src = page.optJSONObject("thumbnail")?.optString("source")
                if (!src.isNullOrBlank() && src.startsWith("https://")) {
                    return@runCatching src
                }
            }
            null
        }.getOrNull()
    }

    private fun extractCommonsImage(jsonStr: String?): String? {
        if (jsonStr.isNullOrBlank()) return null
        return runCatching {
            val pages = JSONObject(jsonStr).optJSONObject("query")?.optJSONObject("pages") ?: return@runCatching null
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val infoArr = page.optJSONArray("imageinfo") ?: continue
                val info = infoArr.optJSONObject(0) ?: continue
                val mime = info.optString("mime").lowercase(Locale.ROOT)
                if (mime == "image/jpeg" || mime == "image/png" || mime == "image/webp") {
                    val url = info.optString("thumburl").ifBlank { info.optString("url") }
                    if (url.startsWith("https://")) {
                        return@runCatching url
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun downloadAndDecodeUrl(imageUrl: String, title: String): WebImageProjectionResult {
        var conn: HttpURLConnection? = null
        return try {
            val parsed = URL(imageUrl)
            if (parsed.protocol != "https" && parsed.protocol != "http") {
                return WebImageProjectionResult(null, title, imageUrl, "Nur HTTP/HTTPS-Bildlinks werden unterstützt.")
            }
            conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return WebImageProjectionResult(null, title, imageUrl, "Server-Fehler $code beim Laden des Bildes.")
            }

            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_IMAGE_BYTES) {
                        return WebImageProjectionResult(null, title, imageUrl, "Bild ist größer als 6 MB.")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return WebImageProjectionResult(null, title, imageUrl, "Antwort ist kein unterstütztes Bildformat.")
            }

            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > MAX_DIM_PX || boundsOpts.outHeight / sampleSize > MAX_DIM_PX) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return WebImageProjectionResult(null, title, imageUrl, "Bild konnte nicht dekodiert werden.")

            WebImageProjectionResult(bitmap = bmp, resolvedTitle = title, sourceUrl = imageUrl)
        } catch (e: Exception) {
            WebImageProjectionResult(
                bitmap = null,
                resolvedTitle = title,
                sourceUrl = imageUrl,
                errorMessage = "Verbindungsfehler: ${e.localizedMessage ?: "Bild nicht erreichbar"}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchText(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 7_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
