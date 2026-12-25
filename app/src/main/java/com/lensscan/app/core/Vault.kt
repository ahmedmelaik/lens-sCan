package com.lensscan.app.core

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A file that opens only with its password. After a short head (mark, rounds, salt) come blocks of [BLOCK] bytes, each
 * closed with AES-256-GCM. A block's nonce is its number and whether it is the last, so blocks cannot be changed,
 * swapped or cut off without being noticed. The key is new for every file because the salt is.
 */
object Vault {
    /** The password does not fit, or the file was damaged at its very start; the two look the same. */
    class Wrong : IOException("wrong password")

    private val MARK = "NASKHV1\n".toByteArray()
    private const val SALT = 16
    private const val TAG = 16
    private const val BLOCK = 1 shl 16
    private const val ROUNDS = 600_000
    const val HEAD = 8 + 4 + SALT

    /** Whether a file that begins with these bytes is one of these. */
    fun isOne(start: ByteArray) = start.size >= MARK.size && MARK.indices.all { start[it] == MARK[it] }

    private fun key(password: String, salt: ByteArray, rounds: Int): SecretKeySpec {
        val spec = PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFKC).toCharArray(), salt, rounds, 256)
        try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }

    private fun cipher(mode: Int, key: SecretKeySpec, head: ByteArray, n: Long, last: Boolean): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(TAG * 8, ByteBuffer.allocate(12).putLong(n).putInt(if (last) 1 else 0).array()))
        updateAAD(head)
    }

    /** What is written here goes to [to] closed. Without close() the file stays incomplete and will not open. */
    fun close(to: OutputStream, password: String): OutputStream {
        val salt = ByteArray(SALT).also { SecureRandom().nextBytes(it) }
        val head = ByteBuffer.allocate(HEAD).put(MARK).putInt(ROUNDS).put(salt).array()
        val key = key(password, salt, ROUNDS)
        to.write(head)
        return object : OutputStream() {
            private val block = ByteArray(BLOCK)
            private var n = 0
            private var count = 0L
            private var done = false

            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

            override fun write(b: ByteArray, off: Int, len: Int) {
                var at = off
                while (at < off + len) {
                    // A full block waits for the next byte, because only then it is known not to be the last.
                    if (n == BLOCK) put(false)
                    val k = minOf(BLOCK - n, off + len - at)
                    b.copyInto(block, n, at, at + k)
                    n += k
                    at += k
                }
            }

            private fun put(last: Boolean) {
                to.write(cipher(Cipher.ENCRYPT_MODE, key, head, count++, last).doFinal(block, 0, n))
                n = 0
            }

            override fun close() {
                if (done) return
                done = true
                to.use { put(true) }
            }
        }
    }

    /** Reads such a file. Throws [Wrong] at once when the password does not fit. Only an end reached by reading proves that the file is whole. */
    fun open(from: InputStream, password: String): InputStream {
        val data = DataInputStream(from)
        val head = ByteArray(HEAD).also { data.readFully(it) }
        if (!isOne(head)) throw IOException("not a vault")
        val rounds = ByteBuffer.wrap(head, MARK.size, 4).int
        // A made-up number must not keep the phone busy for hours.
        if (rounds !in 1..10_000_000) throw IOException("damaged")
        val key = key(password, head.copyOfRange(HEAD - SALT, HEAD), rounds)
        return object : InputStream() {
            private var ahead = part()
            private var count = 0L
            private var block = ByteArray(0)
            private var at = 0
            private var ended = false

            init { next() }

            private fun part(): ByteArray {
                val b = ByteArray(BLOCK + TAG)
                var n = 0
                while (n < b.size) { val k = data.read(b, n, b.size - n); if (k < 0) break; n += k }
                return if (n == b.size) b else b.copyOf(n)
            }

            private fun next() {
                val now = ahead
                if (now.size < TAG) throw EOFException()
                ahead = if (now.size == BLOCK + TAG) part() else ByteArray(0)
                ended = ahead.isEmpty()
                block = try { cipher(Cipher.DECRYPT_MODE, key, head, count, ended).doFinal(now) } catch (e: GeneralSecurityException) {
                    throw if (count == 0L) Wrong() else IOException("damaged", e)
                }
                count++
                at = 0
            }

            override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 255 }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                while (at == block.size) { if (ended) return -1; next() }
                val k = minOf(len, block.size - at)
                block.copyInto(b, off, at, at + k)
                at += k
                return k
            }

            override fun close() = from.close()
        }
    }
}
