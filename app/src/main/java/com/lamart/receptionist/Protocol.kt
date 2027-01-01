package com.lamart.receptionist

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object Rules {
    fun phone(value: String): String? {
        if (!value.matches(Regex("[+0-9() .-]+"))) return null
        val d = value.filter(Char::isDigit)
        return when { d.length == 10 -> "+1$d"; d.length == 11 && d.startsWith("1") -> "+$d"; else -> null }
    }
    fun command(body: String) = body.trim().uppercase()
    fun isStop(body: String) = command(body) in setOf("OUT", "STOP", "STOPALL", "UNSUBSCRIBE", "CANCEL", "END", "QUIT", "REVOKE", "OPT OUT")
    fun isOptIn(body: String) = command(body) == "JOIN"
    fun socialLink(value: String): Boolean = runCatching {
        val u = URI(value.trim())
        u.scheme == "https" && u.userInfo == null && (u.port == -1 || u.port == 443) &&
            (u.host?.lowercase() in setOf("facebook.com", "www.facebook.com", "m.facebook.com", "fb.watch", "instagram.com", "www.instagram.com", "tiktok.com", "www.tiktok.com", "vm.tiktok.com", "vt.tiktok.com"))
    }.getOrDefault(false)
}

data class Packet(val id: String, val at: Long, val type: String, val fields: List<String>)
object Protocol {
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()
    fun newKey(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    fun validKey(key: String) = key.matches(Regex("[a-fA-F0-9]{32}"))
    fun packet(type: String, vararg fields: String) = Packet(UUID.randomUUID().toString(), System.currentTimeMillis(), type, fields.toList())
    private fun tag(key: String, value: String): ByteArray {
        require(validKey(key))
        val bytes = key.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(bytes, "HmacSHA256")); doFinal(value.toByteArray(Charsets.UTF_8)) }
    }
    fun encode(key: String, p: Packet): String {
        require(p.type in setOf("REQUEST", "REPLY", "STATE", "PROMO", "PING", "PONG", "ACK"))
        val unsigned = listOf("LAM1", p.id, p.at.toString(), p.type).plus(p.fields.map { encoder.encodeToString(it.toByteArray(Charsets.UTF_8)) }).joinToString("|")
        return unsigned + "|" + encoder.encodeToString(tag(key, unsigned))
    }
    fun decode(key: String, text: String, now: Long = System.currentTimeMillis()): Packet? = runCatching {
        require(text.length <= 24000)
        val parts = text.split('|')
        require(parts.size >= 6 && parts[0] == "LAM1")
        require(MessageDigest.isEqual(tag(key, text.substringBeforeLast('|')), decoder.decode(parts.last())))
        UUID.fromString(parts[1])
        val at = parts[2].toLong()
        require(at <= now + 5 * 60_000 && at >= now - 24 * 60 * 60_000)
        val type = parts[3]
        val fields = parts.subList(4, parts.lastIndex).map { String(decoder.decode(it), Charsets.UTF_8) }
        require(fields.size == when(type) { "REQUEST" -> 3; "REPLY", "PROMO" -> 2; "STATE", "PING", "PONG", "ACK" -> 1; else -> -1 })
        Packet(parts[1], at, type, fields)
    }.getOrNull()
}


data class ConnectionDetails(val main: String, val employee: String, val key: String)
object Pairing {
    const val PREFIX="LAMSETUP1:"
    fun encode(main: String, employee: String, key: String): String {
        require(Rules.phone(main)!=null && Rules.phone(employee)!=null && main!=employee && Protocol.validKey(key))
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString("$main|$employee|$key".toByteArray(Charsets.UTF_8))
    }
    fun decode(text: String): ConnectionDetails? = runCatching {
        val code=text.trim();require(code.startsWith(PREFIX) && code.length<400)
        val fields=String(Base64.getUrlDecoder().decode(code.removePrefix(PREFIX)),Charsets.UTF_8).split('|')
        require(fields.size==3)
        val main=Rules.phone(fields[0]);val employee=Rules.phone(fields[1]);val key=fields[2].lowercase()
        require(main!=null && employee!=null && main!=employee && Protocol.validKey(key))
        ConnectionDetails(main,employee,key)
    }.getOrNull()
}
