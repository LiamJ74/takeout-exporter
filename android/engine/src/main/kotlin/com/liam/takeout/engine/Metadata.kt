package com.liam.takeout.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDateTime
import java.time.ZoneOffset

data class Sidecar(val takenTimestamp: Long? = null, val lat: Double? = null, val lon: Double? = null)

private val json = Json { ignoreUnknownKeys = true }

/** Null if the JSON is unreadable/truncated. Never throws. */
fun parseSidecar(bytes: ByteArray): Sidecar? = try {
    val root = json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
    val ts = (root["photoTakenTime"] as? JsonObject)?.get("timestamp")
        ?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
        ?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toLongOrNull()
    val geo = root["geoData"] as? JsonObject
    val lat = geo?.get("latitude")?.let { runCatching { it.jsonPrimitive.doubleOrNull }.getOrNull() }
    val lon = geo?.get("longitude")?.let { runCatching { it.jsonPrimitive.doubleOrNull }.getOrNull() }
    val gps = lat != null && lon != null && !(lat == 0.0 && lon == 0.0)
    Sidecar(ts, if (gps) lat else null, if (gps) lon else null)
} catch (e: Exception) {
    null
}

private val numbered = Regex("""^(.*)\((\d+)\)(\.[^.\\/]+)$""")      // photo(1).jpg
private val numberedJson = Regex("""^(.*)(\.[^.\\/]+)\((\d+)\)$""")  // photo.jpg(1)

fun sidecarNamesFor(photoPath: String): List<String> {
    val names = mutableListOf("$photoPath.json", "$photoPath.supplemental-metadata.json")
    numbered.matchEntire(photoPath)?.let { names += "${it.groupValues[1]}${it.groupValues[3]}(${it.groupValues[2]}).json" }
    return names
}

fun photoNameFor(jsonPath: String): String {
    val base = when {
        jsonPath.endsWith(".supplemental-metadata.json") -> jsonPath.removeSuffix(".supplemental-metadata.json")
        else -> jsonPath.removeSuffix(".json")
    }
    return numberedJson.matchEntire(base)?.let { "${it.groupValues[1]}(${it.groupValues[3]})${it.groupValues[2]}" } ?: base
}

private val dateTime = Regex("""(\d{4})(\d{2})(\d{2})[_-]?(\d{2})(\d{2})(\d{2})""")
private val dateOnly = Regex("""(\d{4})-(\d{2})-(\d{2})""")

/** Epoch seconds (UTC) from the basename, or null. */
fun dateFromFilename(path: String): Long? {
    val name = path.substringAfterLast('/')
    val g = (dateTime.find(name) ?: dateOnly.find(name))?.groupValues?.drop(1)?.map { it.toInt() } ?: return null
    return try {
        LocalDateTime.of(g[0], g[1], g[2], g.getOrElse(3) { 0 }, g.getOrElse(4) { 0 }, g.getOrElse(5) { 0 })
            .toEpochSecond(ZoneOffset.UTC)
    } catch (e: java.time.DateTimeException) {
        null
    }
}

/** Pairs photos with sidecars arriving in any order. */
class Pairer {
    private val sidecars = HashMap<String, Sidecar>()   // keyed by photo path
    private val pending = LinkedHashSet<String>()       // photos awaiting a sidecar

    fun pushJson(jsonPath: String, sidecar: Sidecar): String? {
        val photo = photoNameFor(jsonPath)
        if (pending.remove(photo)) return photo // caller holds the sidecar; don't stash
        sidecars[photo] = sidecar
        return null
    }

    fun pushPhoto(photoPath: String): Sidecar? {
        sidecars.remove(photoPath)?.let { return it }
        pending.add(photoPath)
        return null
    }

    fun take(photoPath: String): Sidecar? = sidecars.remove(photoPath)

    fun flush(): List<String> = pending.toList().also { pending.clear() }
}
