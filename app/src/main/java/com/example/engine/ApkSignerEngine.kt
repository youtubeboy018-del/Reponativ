package com.example.engine

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.Date
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Pure-Kotlin APK Builder + Signer supporting:
 * - 4-byte aligned STORED resources.arsc (required by Android 11+)
 * - JAR v1 Signing (META-INF/MANIFEST.MF, CERT.SF, CERT.RSA PKCS#7 SignedData)
 * - APK Signature Scheme v2 Signing (0x7109871a block, required by Android 11+ / API 30+)
 */
object ApkSignerEngine {

    private const val APK_SIG_BLOCK_MAGIC_LO = 0x20676953204b5041L // "APK Sig "
    private const val APK_SIG_BLOCK_MAGIC_HI = 0x3234206b636f6c42L // "Block 42"
    private const val APK_SIGNATURE_SCHEME_V2_BLOCK_ID = 0x7109871a
    private const val SIG_ALG_RSA_PKCS1_SHA256 = 0x0103
    private const val CONTENT_DIGEST_CHUNKED_SHA256 = 0x0103

    data class ZipInputEntry(
        val name: String,
        val bytes: ByteArray,
        val storeUncompressed: Boolean = false
    )

    data class SigningIdentity(
        val keyPair: KeyPair,
        val certDer: ByteArray
    )

    fun generateEphemeralIdentity(commonName: String = "Faysal Native Release"): SigningIdentity {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val certDer = buildSelfSignedCertDer(kp, commonName)
        return SigningIdentity(kp, certDer)
    }

    fun loadOrCreatePersistentIdentity(
        keyStoreDir: File,
        commonName: String = "Faysal Native Release"
    ): SigningIdentity {
        val keyFile = File(keyStoreDir, "faysal_release_pkcs8.key")
        val certFile = File(keyStoreDir, "faysal_release_cert.der")
        if (keyFile.exists() && certFile.exists()) {
            val loaded = runCatching {
                val privBytes = keyFile.readBytes()
                val certBytes = certFile.readBytes()
                val privKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(privBytes))
                val cert = CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(certBytes))
                SigningIdentity(KeyPair(cert.publicKey, privKey), certBytes)
            }.getOrNull()
            if (loaded != null) return loaded
        }

        val fresh = generateEphemeralIdentity(commonName)
        runCatching {
            if (!keyStoreDir.exists()) keyStoreDir.mkdirs()
            keyFile.writeBytes(fresh.keyPair.private.encoded)
            certFile.writeBytes(fresh.certDer)
        }
        return fresh
    }

    fun writeSignedApk(
        outputFile: File,
        entries: List<ZipInputEntry>,
        identity: SigningIdentity = generateEphemeralIdentity()
    ): String {
        val sha256 = MessageDigest.getInstance("SHA-256")
        val b64 = Base64.getEncoder()

        // 1. Build v1 MANIFEST.MF & CERT.SF & CERT.RSA
        val mfSb = StringBuilder()
        mfSb.appendLine("Manifest-Version: 1.0")
        mfSb.appendLine("Created-By: Faysal Native APK Signer")
        mfSb.appendLine()

        val sfEntriesSb = StringBuilder()
        entries.forEach { entry ->
            val digestB64 = b64.encodeToString(sha256.digest(entry.bytes))
            val entryHeader = "Name: ${entry.name}\r\nSHA-256-Digest: $digestB64\r\n\r\n"
            mfSb.append(entryHeader)

            val entrySectionDigest = b64.encodeToString(sha256.digest(entryHeader.toByteArray(Charsets.UTF_8)))
            sfEntriesSb.append("Name: ${entry.name}\r\nSHA-256-Digest: $entrySectionDigest\r\n\r\n")
        }

        val mfBytes = mfSb.toString().replace("\n", "\r\n").replace("\r\r\n", "\r\n").toByteArray(Charsets.UTF_8)
        val mfDigestB64 = b64.encodeToString(sha256.digest(mfBytes))

        val sfHeader = "Signature-Version: 1.0\r\nCreated-By: Faysal Native Signer\r\nX-Android-APK-Signed: 2\r\nSHA-256-Digest-Manifest: $mfDigestB64\r\n\r\n"
        val sfBytes = (sfHeader + sfEntriesSb.toString()).toByteArray(Charsets.UTF_8)
        val certRsaBytes = buildPkcs7SignedData(sfBytes, identity.keyPair.private, identity.certDer)

        val allEntries = entries + listOf(
            ZipInputEntry("META-INF/MANIFEST.MF", mfBytes),
            ZipInputEntry("META-INF/CERT.SF", sfBytes),
            ZipInputEntry("META-INF/CERT.RSA", certRsaBytes)
        )

        // 2. Write ZIP entries manually so STORED entries (resources.arsc) are 4-byte aligned
        val contentsOut = ByteArrayOutputStream()
        val centralDirOut = ByteArrayOutputStream()
        var entryCount = 0

        allEntries.forEach { entry ->
            val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
            val crc32 = CRC32().apply { update(entry.bytes) }.value
            val uncompressedSize = entry.bytes.size

            val compressedBytes: ByteArray
            val method: Int
            if (entry.storeUncompressed) {
                compressedBytes = entry.bytes
                method = 0 // STORED
            } else {
                val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
                deflater.setInput(entry.bytes)
                deflater.finish()
                val tmp = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (!deflater.finished()) {
                    val count = deflater.deflate(buf)
                    tmp.write(buf, 0, count)
                }
                deflater.end()
                val deflated = tmp.toByteArray()
                if (deflated.size < uncompressedSize) {
                    compressedBytes = deflated
                    method = 8 // DEFLATED
                } else {
                    compressedBytes = entry.bytes
                    method = 0
                }
            }

            // 4-byte alignment padding in extra field for STORED entries
            val headerLenBeforeExtra = 30 + nameBytes.size
            val currentPos = contentsOut.size()
            val extraBytes = if (method == 0) {
                val rem = (currentPos + headerLenBeforeExtra) % 4
                val pad = if (rem == 0) 0 else (4 - rem)
                ByteArray(pad)
            } else {
                ByteArray(0)
            }

            val localOffset = contentsOut.size()
            val lfh = leBuffer(30 + nameBytes.size + extraBytes.size)
            lfh.putInt(0x04034b50) // Local file header signature
            lfh.putShort(20) // version needed
            lfh.putShort(0x0800.toShort()) // UTF-8 flag
            lfh.putShort(method.toShort())
            lfh.putShort(0) // mod time
            lfh.putShort(0x5421) // mod date
            lfh.putInt(crc32.toInt())
            lfh.putInt(compressedBytes.size)
            lfh.putInt(uncompressedSize)
            lfh.putShort(nameBytes.size.toShort())
            lfh.putShort(extraBytes.size.toShort())
            lfh.put(nameBytes)
            lfh.put(extraBytes)
            contentsOut.write(lfh.array())
            contentsOut.write(compressedBytes)

            val cdh = leBuffer(46 + nameBytes.size)
            cdh.putInt(0x02014b50) // Central directory header
            cdh.putShort(20)
            cdh.putShort(20)
            cdh.putShort(0x0800.toShort())
            cdh.putShort(method.toShort())
            cdh.putShort(0)
            cdh.putShort(0x5421)
            cdh.putInt(crc32.toInt())
            cdh.putInt(compressedBytes.size)
            cdh.putInt(uncompressedSize)
            cdh.putShort(nameBytes.size.toShort())
            cdh.putShort(0) // extra len
            cdh.putShort(0) // comment len
            cdh.putShort(0) // disk start
            cdh.putShort(0) // internal attrs
            cdh.putInt(0) // external attrs
            cdh.putInt(localOffset)
            cdh.put(nameBytes)
            centralDirOut.write(cdh.array())
            entryCount++
        }

        val contentsBytes = contentsOut.toByteArray()
        val cdBytes = centralDirOut.toByteArray()

        // 3. Build EoCD template (CD offset will be updated after inserting APK Signing Block v2)
        val eocdBeforeOffset = buildEocd(entryCount, cdBytes.size, contentsBytes.size)

        // 4. Compute APK Signature Scheme v2 digest over (contents, cd, eocdWithPlaceholderOffset)
        val v2Digest = computeApkV2Digest(contentsBytes, cdBytes, eocdBeforeOffset)
        val sigBlock = buildApkSigningBlockV2(v2Digest, identity)

        // 5. Final EoCD with updated Central Directory offset = contentsBytes.size + sigBlock.size
        val finalCdOffset = contentsBytes.size + sigBlock.size
        val finalEocd = buildEocd(entryCount, cdBytes.size, finalCdOffset)

        FileOutputStream(outputFile).use { fos ->
            fos.write(contentsBytes)
            fos.write(sigBlock)
            fos.write(cdBytes)
            fos.write(finalEocd)
        }

        val finalHash = MessageDigest.getInstance("SHA-256")
        finalHash.update(contentsBytes)
        finalHash.update(sigBlock)
        finalHash.update(cdBytes)
        finalHash.update(finalEocd)
        return finalHash.digest().joinToString("") { "%02x".format(it) }
    }

    private fun buildEocd(entryCount: Int, cdSize: Int, cdOffset: Int): ByteArray {
        val eocd = leBuffer(22)
        eocd.putInt(0x06054b50)
        eocd.putShort(0)
        eocd.putShort(0)
        eocd.putShort(entryCount.toShort())
        eocd.putShort(entryCount.toShort())
        eocd.putInt(cdSize)
        eocd.putInt(cdOffset)
        eocd.putShort(0)
        return eocd.array()
    }

    private fun computeApkV2Digest(contents: ByteArray, cd: ByteArray, eocd: ByteArray): ByteArray {
        // Set EoCD central dir offset to contents.size (already set in eocd param)
        val chunkDigests = mutableListOf<ByteArray>()
        val chunkSize = 1024 * 1024

        fun hashSection(data: ByteArray) {
            var offset = 0
            if (data.isEmpty()) {
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xa5.toByte())
                md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(0).array())
                chunkDigests.add(md.digest())
                return
            }
            while (offset < data.size) {
                val len = minOf(chunkSize, data.size - offset)
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xa5.toByte())
                md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(len).array())
                md.update(data, offset, len)
                chunkDigests.add(md.digest())
                offset += len
            }
        }

        hashSection(contents)
        hashSection(cd)
        hashSection(eocd)

        val topMd = MessageDigest.getInstance("SHA-256")
        topMd.update(0x5a.toByte())
        topMd.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(chunkDigests.size).array())
        chunkDigests.forEach { topMd.update(it) }
        return topMd.digest()
    }

    private fun buildApkSigningBlockV2(digest: ByteArray, identity: SigningIdentity): ByteArray {
        val pubKeyDer = identity.keyPair.public.encoded

        // SignedData
        val digestsList = lengthPrefixed(
            lengthPrefixed(
                ByteBuffer.allocate(4 + 4 + digest.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(CONTENT_DIGEST_CHUNKED_SHA256)
                    putInt(digest.size)
                    put(digest)
                }.array()
            )
        )
        val certsList = lengthPrefixed(lengthPrefixed(identity.certDer))
        val attrsList = ByteArray(0)

        val signedData = ByteArrayOutputStream().apply {
            write(digestsList)
            write(certsList)
            write(lengthPrefixed(attrsList))
        }.toByteArray()

        val sigBytes = Signature.getInstance("SHA256withRSA").apply {
            initSign(identity.keyPair.private)
            update(signedData)
        }.sign()

        val signaturesList = lengthPrefixed(
            lengthPrefixed(
                ByteBuffer.allocate(4 + 4 + sigBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(SIG_ALG_RSA_PKCS1_SHA256)
                    putInt(sigBytes.size)
                    put(sigBytes)
                }.array()
            )
        )

        val signerBytes = ByteArrayOutputStream().apply {
            write(lengthPrefixed(signedData))
            write(signaturesList)
            write(lengthPrefixed(pubKeyDer))
        }.toByteArray()

        val v2SchemeValue = lengthPrefixed(lengthPrefixed(signerBytes))

        // Pair: uint64 size (4 + value.size), uint32 ID, bytes value
        val pairSize = 4L + v2SchemeValue.size
        val pair = ByteArrayOutputStream().apply {
            write(leLong(pairSize))
            write(leInt(APK_SIGNATURE_SCHEME_V2_BLOCK_ID))
            write(v2SchemeValue)
        }.toByteArray()

        // Total block size after first uint64 size = pair.size + 8 (size2) + 16 (magic)
        val sizeField = pair.size.toLong() + 8L + 16L
        return ByteArrayOutputStream().apply {
            write(leLong(sizeField))
            write(pair)
            write(leLong(sizeField))
            write(leLong(APK_SIG_BLOCK_MAGIC_LO))
            write(leLong(APK_SIG_BLOCK_MAGIC_HI))
        }.toByteArray()
    }

    private fun lengthPrefixed(data: ByteArray): ByteArray =
        ByteBuffer.allocate(4 + data.size).order(ByteOrder.LITTLE_ENDIAN).putInt(data.size).put(data).array()

    private fun leInt(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun leLong(v: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array()

    private fun leBuffer(capacity: Int): ByteBuffer =
        ByteBuffer.allocate(capacity).order(ByteOrder.LITTLE_ENDIAN)

    // --- Pure-Kotlin ASN.1 DER X.509 Certificate & PKCS#7 Generator ---

    private fun buildSelfSignedCertDer(kp: KeyPair, commonName: String): ByteArray {
        val sha256WithRsaOid = derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11))
        val algId = derSeq(sha256WithRsaOid + derNull())
        val cnAttr = derSeq(derOid(intArrayOf(2, 5, 4, 3)) + derUtf8(commonName))
        val name = derSeq(derSet(cnAttr))

        val jan2024Ms = 1704067200000L
        val now = Date(minOf(System.currentTimeMillis() - 86400_000L, jan2024Ms))
        val exp = Date(maxOf(System.currentTimeMillis(), jan2024Ms) + 3650L * 86400_000L) // ~10+ years
        val validity = derSeq(derUtcTime(now) + derUtcTime(exp))

        val versionTag = derExplicit(0, derInt(BigInteger.valueOf(2))) // v3
        val serial = derInt(BigInteger.valueOf(System.currentTimeMillis() and 0x7FFFFFFFL).max(BigInteger.ONE))

        val tbs = derSeq(
            versionTag +
                serial +
                algId +
                name +
                validity +
                name +
                kp.public.encoded
        )

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(kp.private)
            update(tbs)
        }.sign()

        return derSeq(tbs + algId + derBitString(sig))
    }

    private fun buildPkcs7SignedData(content: ByteArray, privateKey: PrivateKey, certDer: ByteArray): ByteArray {
        val sha256Oid = derOid(intArrayOf(2, 16, 840, 1, 101, 3, 4, 2, 1))
        val sha256AlgId = derSeq(sha256Oid + derNull())
        val rsaOid = derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 1))
        val rsaAlgId = derSeq(rsaOid + derNull())

        val dataOid = derOid(intArrayOf(1, 2, 840, 113549, 1, 7, 1))
        val signedDataOid = derOid(intArrayOf(1, 2, 840, 113549, 1, 7, 2))

        val (issuerBytes, serialBytes) = extractIssuerAndSerialFromCert(certDer)
        val issuerAndSerial = derSeq(issuerBytes + serialBytes)

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(content)
        }.sign()

        val signerInfo = derSeq(
            derInt(BigInteger.ONE) +
                issuerAndSerial +
                sha256AlgId +
                rsaAlgId +
                derOctetString(sig)
        )

        val signedData = derSeq(
            derInt(BigInteger.ONE) +
                derSet(sha256AlgId) +
                derSeq(dataOid) +
                derContextConstructed(0, certDer) +
                derSet(signerInfo)
        )

        return derSeq(signedDataOid + derExplicit(0, signedData))
    }

    private fun extractIssuerAndSerialFromCert(certDer: ByteArray): Pair<ByteArray, ByteArray> {
        // Navigate cert -> tbs -> [0] version -> serial INTEGER -> sigAlg -> issuer Name
        var pos = skipTagAndLen(certDer, 0) // outer seq -> tbs start
        pos = skipTagAndLen(certDer, pos) // tbs seq -> first field
        if ((certDer[pos].toInt() and 0xFF) == 0xA0) {
            val lenInfo = readDerLen(certDer, pos + 1)
            pos = pos + 1 + lenInfo.second + lenInfo.first
        }
        val serLen = readDerLen(certDer, pos + 1)
        val serialTotal = 1 + serLen.second + serLen.first
        val serialBytes = certDer.copyOfRange(pos, pos + serialTotal)
        pos += serialTotal

        // Skip signature AlgorithmIdentifier
        val sigAlgLen = readDerLen(certDer, pos + 1)
        pos += 1 + sigAlgLen.second + sigAlgLen.first

        // Read issuer Name SEQUENCE
        val issuerLen = readDerLen(certDer, pos + 1)
        val issuerTotal = 1 + issuerLen.second + issuerLen.first
        val issuerBytes = certDer.copyOfRange(pos, pos + issuerTotal)

        return issuerBytes to serialBytes
    }

    private fun skipTagAndLen(data: ByteArray, offset: Int): Int {
        val lenInfo = readDerLen(data, offset + 1)
        return offset + 1 + lenInfo.second
    }

    private fun readDerLen(data: ByteArray, offset: Int): Pair<Int, Int> {
        val first = data[offset].toInt() and 0xFF
        if ((first and 0x80) == 0) return first to 1
        val numBytes = first and 0x7F
        var len = 0
        for (i in 1..numBytes) {
            len = (len shl 8) or (data[offset + i].toInt() and 0xFF)
        }
        return len to (1 + numBytes)
    }

    private fun derTag(tag: Int, body: ByteArray): ByteArray {
        val lenBytes = when {
            body.size < 128 -> byteArrayOf(body.size.toByte())
            body.size < 256 -> byteArrayOf(0x81.toByte(), body.size.toByte())
            else -> byteArrayOf(0x82.toByte(), (body.size shr 8).toByte(), body.size.toByte())
        }
        return byteArrayOf(tag.toByte()) + lenBytes + body
    }

    private fun derSeq(body: ByteArray) = derTag(0x30, body)
    private fun derSet(body: ByteArray) = derTag(0x31, body)
    private fun derNull() = byteArrayOf(0x05, 0x00)
    private fun derInt(v: BigInteger) = derTag(0x02, v.toByteArray())
    private fun derOctetString(b: ByteArray) = derTag(0x04, b)
    private fun derUtf8(s: String) = derTag(0x0C, s.toByteArray(Charsets.UTF_8))
    private fun derExplicit(tagNum: Int, inner: ByteArray) = derTag(0xA0 or tagNum, inner)
    private fun derContextConstructed(tagNum: Int, inner: ByteArray) = derTag(0xA0 or tagNum, inner)
    private fun derBitString(bytes: ByteArray) = derTag(0x03, byteArrayOf(0x00) + bytes)

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = java.text.SimpleDateFormat("yyMMddHHmmss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return derTag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = mutableListOf<Int>()
            stack.add(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                stack.add((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            for (j in stack.size - 1 downTo 0) {
                out.write(stack[j])
            }
        }
        return derTag(0x06, out.toByteArray())
    }
}
