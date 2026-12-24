// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

fun sha256Hex(s: String): String =
    MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

/** Sponsor / intro / outro segments. Only the first 4 characters of a hash of the video id are sent,
 *  so the server sees a bucket shared by thousands of videos, never the video you're watching. */
class SponsorBlock(private val client: OkHttpClient) {
    @Serializable data class Segment(val category: String, val start: Double, val end: Double, val action: String = "skip")

    enum class Category(val key: String, val label: String) {
        SPONSOR("sponsor", "Sponsor"), SELFPROMO("selfpromo", "Self-promotion"),
        INTERACTION("interaction", "Like and subscribe reminders"), INTRO("intro", "Intro"),
        OUTRO("outro", "End cards and credits"), PREVIEW("preview", "Previews and recaps"),
        FILLER("filler", "Off-topic filler"), MUSIC_OFFTOPIC("music_offtopic", "Non-music parts of music videos"),
    }

    fun segments(videoId: String, categories: Collection<String>): List<Segment> {
        if (categories.isEmpty()) return emptyList()
        val prefix = sha256Hex(videoId).take(4)
        val cats = categories.joinToString(",", "[", "]") { "\"$it\"" }
        val url = "https://sponsor.ajay.app/api/skipSegments/$prefix?categories=" + java.net.URLEncoder.encode(cats, "UTF-8")
        val body = client.newCall(Request.Builder().url(url).build()).execute().use { if (it.code == 404) return emptyList(); it.body?.string() ?: "" }
        return parseSegments(body, videoId)
    }

    companion object {
        fun parseSegments(body: String, videoId: String): List<Segment> {
            val arr = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return emptyList()
            val mine = arr.firstOrNull { it.jsonObject["videoID"]?.jsonPrimitive?.content == videoId }?.jsonObject ?: return emptyList()
            return (mine["segments"] as? JsonArray ?: return emptyList()).mapNotNull { e ->
                val o = e.jsonObject
                val seg = o["segment"]?.jsonArray ?: return@mapNotNull null
                Segment(o["category"]?.jsonPrimitive?.content ?: "sponsor", seg[0].jsonPrimitive.double, seg[1].jsonPrimitive.double, o["actionType"]?.jsonPrimitive?.content ?: "skip")
            }.filter { it.end > it.start }.sortedBy { it.start }
        }
    }
}

/**
 * The signed fix file. Music TV only obeys it if the signature matches the public key built into
 * the app, so nobody but the key holder can change how the app behaves.
 */
object FixFile {
    @Serializable
    data class Fix(
        val version: Int = 1,
        val issued: Long = 0,
        val engineOrder: List<String> = emptyList(),
        val verifyStreams: Boolean = true,
        val minYtdlp: String = "",
        val forceYtdlpUpdate: Boolean = false,
        val notice: String = "",
        val disabledFeatures: List<String> = emptyList(),
    )

    @Serializable private data class Envelope(val payload: String, val sig: String)

    fun verify(text: String, publicKeyB64: String): Fix? = runCatching {
        val env = json.decodeFromString(Envelope.serializer(), text)
        val payload = Base64.getDecoder().decode(env.payload)
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64)))
        val ok = Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(payload); verify(Base64.getDecoder().decode(env.sig)) }
        if (!ok) null else json.decodeFromString(Fix.serializer(), String(payload))
    }.getOrNull()

    fun sign(fix: Fix, privateKey: java.security.PrivateKey): String {
        val payload = json.encodeToString(Fix.serializer(), fix).toByteArray()
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(privateKey); update(payload); sign() }
        return json.encodeToString(Envelope.serializer(), Envelope(Base64.getEncoder().encodeToString(payload), Base64.getEncoder().encodeToString(sig)))
    }
}
