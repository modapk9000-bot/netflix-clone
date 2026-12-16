package com.lagradost.cloudstream3.extractors.helper

import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.base64DecodeArray
import com.lagradost.cloudstream3.base64Encode
import com.lagradost.cloudstream3.utils.AppUtils
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object AesHelper {
    data class AesData(
        @JsonProperty("ct") val ct: String = "",
        @JsonProperty("iv") val iv: String = "",
        @JsonProperty("s") val s: String = ""
    )

    suspend fun cryptoAESHandler(data: String, pass: ByteArray, encrypt: Boolean = true, padding: Boolean = true): String? {
        val parse = AppUtils.tryParseJson<AesData>(data) ?: return null
        val (key, iv) = generateKeyAndIv(pass, parse.s.hexToByteArray(), 32, parse.iv.length / 2, parse.s.length / 2) ?: return null
        val cipher = Cipher.getInstance(if (padding) "AES/CBC/PKCS5Padding" else "AES/CBC/NoPadding")
        cipher.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return if (!encrypt) cipher.doFinal(base64DecodeArray(parse.ct)).decodeToString()
        else base64Encode(cipher.doFinal(parse.ct.encodeToByteArray()))
    }

    fun cryptoAESHandler(data: String, pass: ByteArray, encrypt: Boolean = true, padding: String): String? = runBlocking {
        cryptoAESHandler(data, pass, encrypt, !padding.endsWith("NoPadding", true))
    }

    fun generateKeyAndIv(
        password: ByteArray,
        salt: ByteArray,
        keyLength: Int = 32,
        ivLength: Int = 16,
        saltLength: Int = salt.size,
        iterations: Int = 1
    ): Pair<ByteArray, ByteArray>? = try {
        val md5 = MessageDigest.getInstance("MD5")
        val target = keyLength + ivLength
        val reqLen = ((target + 15) / 16) * 16
        val out = ByteArray(reqLen)
        var pos = 0
        while (pos < target) {
            md5.reset()
            if (pos > 0) md5.update(out, pos - 16, 16)
            md5.update(password)
            md5.update(salt, 0, saltLength.coerceAtMost(salt.size))
            var dig = md5.digest()
            for (i in 1 until iterations) { md5.reset(); dig = md5.digest(dig) }
            System.arraycopy(dig, 0, out, pos, 16)
            pos += 16
        }
        out.copyOfRange(0, keyLength) to out.copyOfRange(keyLength, target)
    } catch (_: Exception) { null }

    fun String.hexToByteArray(): ByteArray {
        val s = trim()
        return ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}

object CryptoJS {
    private const val APPEND = "Salted__"

    fun encrypt(password: String, plainText: String): String {
        val salt = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val (key, iv) = AesHelper.generateKeyAndIv(password.encodeToByteArray(), salt, 32, 16, 8) ?: return ""
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        val ct = cipher.doFinal(plainText.encodeToByteArray())
        return base64Encode(APPEND.encodeToByteArray() + salt + ct)
    }

    fun decrypt(password: String, cipherText: String): String {
        val raw = base64DecodeArray(cipherText)
        val salt = raw.copyOfRange(8, 16)
        val ct = raw.copyOfRange(16, raw.size)
        val (key, iv) = AesHelper.generateKeyAndIv(password.encodeToByteArray(), salt, 32, 16, 8) ?: return ""
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(ct).decodeToString()
    }
}
