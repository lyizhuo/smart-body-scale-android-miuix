package com.example.dianzicheng

import android.util.Base64
import com.example.dianzicheng.data.sync.MiHealthSyncManager
import com.example.dianzicheng.domain.BodyMeasurement
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MiHealthSyncManagerTest {

    private val manager = MiHealthSyncManager(
        preferenceManager = mockPreferenceManager()
    )

    @Test
    fun buildWeightRecordUsesXiaomiFieldNamesAndScales() {
        val measurement = BodyMeasurement(
            id = "measurement-1",
            measuredAtEpochMs = 1_700_000_000_000L,
            weightKg = 70.0,
            impedanceOhm = 500.0,
            bmi = 22.2,
            bodyFatPct = 20.0,
            muscleKg = 52.5,
            waterPct = 52.0,
            proteinPct = 16.0,
            boneMassKg = 3.0
        )

        val record = manager.buildWeightRecord(measurement)
        val value = JSONObject(record.getString("value"))

        assertEquals("weight", record.getString("key"))
        assertEquals("default", record.getString("sid"))
        assertEquals(1_700_000_000L, record.getLong("time"))
        assertEquals(70.0, value.getDouble("weight"), 0.0001)
        assertEquals(20.0, value.getDouble("body_fat_rate"), 0.0001)
        assertEquals(52.5, value.getDouble("muscle_mass"), 0.0001)
        assertEquals(3.0, value.getDouble("bone_mass"), 0.0001)
        assertEquals(52.0, value.getDouble("moisture_rate"), 0.0001)
        assertEquals(36.4, value.getDouble("body_moisture_mass"), 0.0001)
        assertEquals(11.2, value.getDouble("protein_mass"), 0.0001)
        assertEquals(14.0, value.getDouble("fat_mass"), 0.0001)
        assertEquals(56.0, value.getDouble("lean_body_mass"), 0.0001)
    }

    @Test
    fun buildWeightRecordOmitsZeroCompositionValues() {
        val measurement = BodyMeasurement(
            id = "measurement-2",
            measuredAtEpochMs = 1_700_000_000_000L,
            weightKg = 70.0,
            impedanceOhm = 0.0,
            bmi = 0.0,
            bodyFatPct = 0.0,
            muscleKg = 0.0,
            waterPct = 0.0,
            proteinPct = 0.0,
            boneMassKg = 0.0
        )

        val value = JSONObject(manager.buildWeightRecord(measurement).getString("value"))

        assertTrue(value.has("weight"))
        assertTrue(!value.has("body_fat_rate"))
        assertTrue(!value.has("bmi"))
    }

    @Test
    fun rc4StreamEncryptValuesDecryptsWithSameStreamOrder() {
        val key = javax.crypto.Mac.getInstance("HmacSHA256").apply {
            init(javax.crypto.spec.SecretKeySpec("test-key".toByteArray(), "HmacSHA256"))
        }.doFinal("seed".toByteArray())
        val entries = listOf("rc4_hash__" to "hash-value", "data" to "{\"phone_id\":\"device\"}")

        val encrypted = manager.rc4StreamEncryptValues(key, entries)
        val plain = entries.sortedBy { it.first }.joinToString("") { it.second }
        val cipherText = encrypted.values.flatMap { Base64.decode(it, Base64.DEFAULT).toList() }.toByteArray()
        val decrypted = String(manager.rc4Crypt(key, cipherText, skip = 1024), Charsets.UTF_8)

        assertEquals(plain, decrypted)
    }

    @Test
    fun signatureMessageSortsParamsAndAppendsSignedNonce() {
        val message = manager.buildSignatureMessage(
            method = "post",
            path = "app/v1/data/up_fitness_data",
            params = mapOf("data" to "payload", "rc4_hash__" to "hash"),
            signedNonce = "signed-nonce"
        )

        assertEquals(
            "POST&/app/v1/data/up_fitness_data&data=payload&rc4_hash__=hash&signed-nonce",
            message
        )
    }

    @Test
    fun signedNonceUsesSha256OfDecodedSsecurityAndNonce() {
        val ssecurity = Base64.encodeToString("ssecurity".toByteArray(), Base64.DEFAULT)
        val nonce = Base64.encodeToString("nonce".toByteArray(), Base64.DEFAULT)
        val expectedHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest("ssecurity".toByteArray() + "nonce".toByteArray())
        val expected = Base64.encodeToString(expectedHash, Base64.NO_WRAP)

        assertEquals(expected, manager.computeSignedNonce(ssecurity, nonce))
    }

    private fun mockPreferenceManager(): com.example.dianzicheng.data.local.PreferenceManager {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        return com.example.dianzicheng.data.local.PreferenceManager(context)
    }
}
