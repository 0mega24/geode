package dev.omega24.geode

import com.google.crypto.tink.Configuration
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.SecretKeyAccess
import com.google.crypto.tink.TinkJsonProtoKeysetFormat
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.aead.AesGcmParameters
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePrivateKey
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.util.Bytes
import com.google.crypto.tink.util.SecretBytes
import com.google.gson.JsonParser
import dev.omega24.geode.together.GoalKeys
import dev.omega24.geode.together.PcKeys
import dev.omega24.geode.together.text
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

class PcKeysTest {
    private val anna = PcKeys()
    private val ben = PcKeys()
    private val eve = PcKeys()

    /** The vector for X25519, HKDF-SHA256 and AES-256-GCM in HpkeTestUtil of Tink 1.24.0 (Apache-2.0). */
    @Test
    fun `it opens what others lock as RFC 9180 says`() {
        val kind = HpkeParameters
            .builder()
            .setVariant(HpkeParameters.Variant.NO_PREFIX)
            .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
            .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
            .setAeadId(HpkeParameters.AeadId.AES_256_GCM)
            .build()
        val public = Bytes.copyFrom("37fda3567bdbd628e88668c3c8d7e97d1d1253b6d4ea6d44c150f741f1bf4431".hexToByteArray())
        val private = "52c4a758a802cd8b936eceea314432798d5baf2d7e9235dc084ab1b9cfa2f736".hexToByteArray()
        val key = HpkePrivateKey.create(
            HpkePublicKey.create(kind, public, null),
            SecretBytes.copyFrom(private, OPEN),
        )
        val all = KeysetHandle.newBuilder().addEntry(KeysetHandle.importKey(key).withFixedId(1).makePrimary()).build()
        val saved = anna.save().asJsonObject
        val text = TinkJsonProtoKeysetFormat.serializeKeyset(all, TINK, OPEN)
        saved.add("locks", JsonParser.parseString(text))
        val locked = "e97b19fa6c773cf938c56fdb3bf409e18a194409c6711ae06dac91c5d4d12001" +
            "d1938cce296aaa40f7469904c24d801c64"
        assertArrayEquals(byteArrayOf(1), PcKeys(saved).unlock(locked.hexToByteArray().text(), "\u0002"))
    }

    /** The keys of a goal, locked for Anna and for Ben. */
    @TestFactory
    fun `who opens the keys of a goal`() = table(
        Case("Anna hers", anna to anna, true),
        Case("Ben his", ben to ben, true),
        Case("Ben hers", anna to ben, false),
        Case("Eve hers", anna to eve, false),
        Case("Eve his", ben to eve, false),
    ) { (whose, who) ->
        val keys = GoalKeys()
        val locked = eve.sealFor(whose.pc, keys.text(), "ring")
        val opened = runCatching { GoalKeys.read(who.openMine(locked, "ring").body) }
        opened.map { it.text() == keys.text() }.getOrDefault(false)
    }

    @Test
    fun `it opens only as what it was sealed for`() {
        val keys = GoalKeys()
        val sealed = anna.seal("140", "report of Anna", keys)
        assertEquals("140", PcKeys.open(sealed, "report of Anna", keys).body)
        assertEquals(null, runCatching { PcKeys.open(sealed, "report of Ben", keys) }.getOrNull())
        val locked = anna.sealFor(ben.pc, "140", "ring 1")
        assertEquals(null, runCatching { ben.openMine(locked, "ring 2") }.getOrNull())
    }

    @Test
    fun `new keys open the last sixteen`() {
        val all = generateSequence(GoalKeys(), GoalKeys::next).take(17).toList()
        val sealed = all.map { anna.seal("140", "report", it) }
        val opens = sealed.map { text -> runCatching { PcKeys.open(text, "report", all.last()) }.isSuccess }
        assertEquals(List(17) { it > 0 }, opens)
        assertEquals(null, runCatching { PcKeys.open(sealed.last(), "report", all.first()) }.getOrNull())
    }

    private fun keys(size: Int, variant: AesGcmParameters.Variant): String {
        val kind = AesGcmParameters
            .builder()
            .setKeySizeBytes(size)
            .setIvSizeBytes(12)
            .setTagSizeBytes(16)
            .setVariant(variant)
            .build()
        return TinkProtoKeysetFormat
            .serializeKeyset(
                KeysetHandle.generateNew(kind, TINK),
                OPEN,
                TINK,
            ).text()
    }

    /** A member writes the keys for the others, so they may be anything. */
    @TestFactory
    fun `which keys of a goal are taken`() = table(
        Case("as ours", keys(32, AesGcmParameters.Variant.TINK), true),
        Case("shorter ones", keys(16, AesGcmParameters.Variant.TINK), false),
        Case("without a name", keys(32, AesGcmParameters.Variant.NO_PREFIX), false),
        Case("no keys", "QUJD", false),
        Case("nothing", "", false),
    ) { text -> runCatching { GoalKeys.read(text) }.isSuccess }

    private companion object {
        val TINK: Configuration = RegistryConfiguration.get()
        val OPEN: SecretKeyAccess = InsecureSecretKeyAccess.get()
    }
}
