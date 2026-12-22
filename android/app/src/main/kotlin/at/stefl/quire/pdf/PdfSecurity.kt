package at.stefl.quire.pdf

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The standard security handler of PDF, revision 4 with AES-128 (AESV2; ISO 32000-1, 7.6.3): the
 * user [password] opens the PDF, the owner password is random and never kept. Printing and copying
 * are allowed. Streams and strings are encrypted with a key of their object ([encrypt]).
 *
 * The password is in PDFDocEncoding, which for revision 4 readers take as Latin-1: a character
 * outside it becomes "?", as in the readers.
 */
internal class PdfSecurity(password: String, random: SecureRandom = SecureRandom()) {
    /** The first (and second) element of the file's /ID. */
    val id: ByteArray = ByteArray(16).also(random::nextBytes)

    private val owner: ByteArray
    private val user: ByteArray
    private val key: ByteArray
    private val random: SecureRandom = random

    init {
        val userPadded = pad(password.toByteArray(Charsets.ISO_8859_1))
        // Algorithm 3: the owner password is random, so nobody can change the permissions.
        val ownerPadded = ByteArray(32).also(random::nextBytes)
        var ownerKey = md5(ownerPadded)
        repeat(50) { ownerKey = md5(ownerKey) }
        var o = rc4(ownerKey, userPadded)
        for (i in 1..19) o = rc4(xor(ownerKey, i), o)
        owner = o

        // Algorithm 2: the file key from the user password.
        var k =
            md5(
                userPadded,
                owner,
                byteArrayOf(
                    PERMISSIONS.toByte(),
                    (PERMISSIONS shr 8).toByte(),
                    (PERMISSIONS shr 16).toByte(),
                    (PERMISSIONS shr 24).toByte(),
                ),
                id,
            )
        repeat(50) { k = md5(k) }
        key = k

        // Algorithm 5: /U, which lets a reader check the password.
        var u = rc4(key, md5(PADDING, id))
        for (i in 1..19) u = rc4(xor(key, i), u)
        user = u + ByteArray(16).also(random::nextBytes)
    }

    /** The encryption dictionary. */
    val dictionary: String
        get() =
            "<< /Filter /Standard /V 4 /R 4 /Length 128 " +
                "/CF << /StdCF << /Type /CryptFilter /CFM /AESV2 /AuthEvent /DocOpen /Length 16 >> >> " +
                "/StmF /StdCF /StrF /StdCF /O ${PdfWriter.hex(owner)} /U ${PdfWriter.hex(user)} " +
                "/P $PERMISSIONS >>"

    /**
     * [data] of the object [id] (generation 0), encrypted: AES-128-CBC with the key of the object
     * (algorithm 1), PKCS#5 padding, the random IV first.
     */
    fun encrypt(id: Int, data: ByteArray): ByteArray {
        val objectKey =
            md5(
                key,
                byteArrayOf(id.toByte(), (id shr 8).toByte(), (id shr 16).toByte(), 0, 0),
                SALT,
            )
        val iv = ByteArray(16).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(objectKey, "AES"), IvParameterSpec(iv))
        return iv + cipher.doFinal(data)
    }

    companion object {
        /**
         * Print (bit 3), copy (bit 5), copy for accessibility (bit 10) and print well (bit 12); the
         * reserved bits are 1.
         */
        const val PERMISSIONS = -1324 // 0xFFFFFAD4

        /** The padding of passwords (algorithm 2). */
        private val PADDING =
            intArrayOf(
                    0x28,
                    0xBF,
                    0x4E,
                    0x5E,
                    0x4E,
                    0x75,
                    0x8A,
                    0x41,
                    0x64,
                    0x00,
                    0x4E,
                    0x56,
                    0xFF,
                    0xFA,
                    0x01,
                    0x08,
                    0x2E,
                    0x2E,
                    0x00,
                    0xB6,
                    0xD0,
                    0x68,
                    0x3E,
                    0x80,
                    0x2F,
                    0x0C,
                    0xA9,
                    0xFE,
                    0x64,
                    0x53,
                    0x69,
                    0x7A,
                )
                .map { it.toByte() }
                .toByteArray()

        private val SALT = "sAlT".toByteArray(Charsets.ISO_8859_1)

        /** [password] cut or padded to 32 bytes. */
        private fun pad(password: ByteArray): ByteArray =
            password.copyOf(minOf(password.size, 32)) +
                PADDING.copyOf(32 - minOf(password.size, 32))

        private fun md5(vararg parts: ByteArray): ByteArray =
            MessageDigest.getInstance("MD5").run {
                parts.forEach(::update)
                digest()
            }

        private fun xor(key: ByteArray, value: Int): ByteArray =
            ByteArray(key.size) { (key[it].toInt() xor value).toByte() }

        /** RC4, for /O and /U only (algorithms 3 and 5). */
        internal fun rc4(key: ByteArray, data: ByteArray): ByteArray {
            val s = IntArray(256) { it }
            var j = 0
            for (i in 0 until 256) {
                j = (j + s[i] + (key[i % key.size].toInt() and 0xff)) and 0xff
                s[i] = s[j].also { s[j] = s[i] }
            }
            var i = 0
            j = 0
            return ByteArray(data.size) { n ->
                i = (i + 1) and 0xff
                j = (j + s[i]) and 0xff
                s[i] = s[j].also { s[j] = s[i] }
                (data[n].toInt() xor s[(s[i] + s[j]) and 0xff]).toByte()
            }
        }
    }
}
