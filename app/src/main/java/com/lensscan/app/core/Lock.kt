package com.lensscan.app.core

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** PDF password protection as in ISO 32000-2 (AES-256, revision 6): the file cannot be opened without [password]. */
internal class Lock(password: String) {
    private val random = SecureRandom()
    private val key = bytes(32)
    private val u: ByteArray
    private val ue: ByteArray
    private val o: ByteArray
    private val oe: ByteArray

    init {
        val user = secret(password)
        val us = bytes(16)
        u = hash(user, us.copyOfRange(0, 8), NONE) + us
        ue = aes(hash(user, us.copyOfRange(8, 16), NONE), ByteArray(16), key)
        // Nobody needs the second, "owner" password, so it is random and forgotten.
        val owner = bytes(24)
        val os = bytes(16)
        o = hash(owner, os.copyOfRange(0, 8), u) + os
        oe = aes(hash(owner, os.copyOfRange(8, 16), u), ByteArray(16), key)
    }

    val dictionary: String
        get() {
            val p = byteArrayOf(-4, -1, -1, -1, -1, -1, -1, -1, 'T'.code.toByte(), 'a'.code.toByte(), 'd'.code.toByte(), 'b'.code.toByte()) + bytes(4)
            val perms = Cipher.getInstance("AES/ECB/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")); doFinal(p) }
            return "<</Filter/Standard/V 5/R 6/Length 256/P -4/CF<</StdCF<</CFM/AESV3/AuthEvent/DocOpen/Length 32>>>>/StmF/StdCF/StrF/StdCF" +
                "/U<${hex(u)}>/UE<${hex(ue)}>/O<${hex(o)}>/OE<${hex(oe)}>/Perms<${hex(perms)}>>>"
        }

    /** One stream or string, with its own start value in front. */
    fun close(data: ByteArray): ByteArray {
        val iv = bytes(16)
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return iv + c.doFinal(data)
    }

    private fun bytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    companion object {
        private val NONE = ByteArray(0)

        fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(java.util.Locale.US, it) }

        private fun secret(p: String): ByteArray = Normalizer.normalize(p, Normalizer.Form.NFKC).toByteArray().let { if (it.size > 127) it.copyOf(127) else it }

        private fun aes(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray =
            Cipher.getInstance("AES/CBC/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)); doFinal(data) }

        /** Algorithm 2.B of the standard: many rounds, so that guessing passwords is slow. */
        private fun hash(pass: ByteArray, salt: ByteArray, extra: ByteArray): ByteArray {
            var k = MessageDigest.getInstance("SHA-256").digest(pass + salt + extra)
            var i = 0
            while (true) {
                val one = pass + k + extra
                val many = ByteArray(one.size * 64) { one[it % one.size] }
                val e = aes(k.copyOfRange(0, 16), k.copyOfRange(16, 32), many)
                val kind = BigInteger(1, e.copyOfRange(0, 16)).mod(BigInteger.valueOf(3)).toInt()
                k = MessageDigest.getInstance(arrayOf("SHA-256", "SHA-384", "SHA-512")[kind]).digest(e)
                i++
                if (i >= 64 && (e.last().toInt() and 255) <= i - 32) break
            }
            return k.copyOf(32)
        }
    }
}
