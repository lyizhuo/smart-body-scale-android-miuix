package com.example.dianzicheng

import com.example.dianzicheng.data.ble.ImpedanceGate
import com.example.dianzicheng.data.ble.MultiScalePacketParser
import com.example.dianzicheng.domain.ScaleModel
import org.junit.Assert.*
import org.junit.Test

/** 帧均取自 2026-11-10 02:53 Xiaomi 15 / AFU-BH-TZ-B1 实测日志。 */
class AfuB1Af45ParserTest {

    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    private val RECORD = "AF 45 00 B3 C4 F0 6A 3C F0 08 80 00 01 33 02 00 00 00 54 0F"

    /** 测量中帧 (hex, kg)，byte5 = 00 未锁定 */
    private val measuring = listOf(
        "AF 45 66 D0 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 1D" to 53.35,
        "AF 45 60 D1 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 18" to 53.60,
        "AF 45 D6 E7 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 04" to 59.35,
        "AF 45 16 EE 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 0B" to 60.95,
        "AF 45 54 EC 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 07" to 60.50,
        "AF 45 D0 E8 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 1F" to 59.60,
        "AF 45 F2 F3 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 0C" to 62.45,
        "AF 45 B4 F5 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 10" to 62.90,
        "AF 45 AC EE 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 01" to 61.10,
        "AF 45 3C F0 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 13" to 61.50,
        "AF 45 0A F0 08 00 02 80 01 88 38 4B 00 00 00 00 00 00 51 01" to 61.45,
    )

    @Test
    fun measuringFramesAreUnstable() {
        for ((h, kg) in measuring) {
            val r = MultiScalePacketParser.parseNotification(hex(h), "0000FFB2-0000-1000-8000-00805F9B34FB")
            assertNotNull(h, r)
            assertEquals(MultiScalePacketParser.PROTOCOL_AFU_B1_AF45, r!!.protocolName)
            assertEquals(h, kg, r.weightKg, 0.001)
            assertFalse(h, r.isStable)
            assertNull(r.impedanceOhm)
        }
    }

    @Test
    fun byte5Bit7IsLock() {
        val r = MultiScalePacketParser.parseNotification(hex("AF 45 3C F0 08 80 02 80 01 88 38 4B 00 00 00 00 00 00 51 13"))
        assertEquals(61.50, r!!.weightKg, 0.001)
        assertTrue(r.isStable)
    }

    @Test
    fun recordFrameIsIgnoredButDetected() {
        assertNull(MultiScalePacketParser.parseNotification(hex(RECORD)))
        assertNull(MultiScalePacketParser.parseNotification(hex(RECORD), null, ScaleModel.AFU_PROTOCOL))
        assertTrue(MultiScalePacketParser.isAfuB1Af45RecordFrame(hex(RECORD)))
        assertFalse(MultiScalePacketParser.isAfuB1Af45RecordFrame(hex(measuring[0].first)))
    }

    @Test
    fun badChecksumRejected() {
        val bad = hex(measuring[0].first).also { it[19] = 0x1C }
        assertNull(MultiScalePacketParser.parseAfuB1Af45(bad))
        assertFalse(MultiScalePacketParser.isAfuB1Af45RecordFrame(hex(RECORD).also { it[19] = 0x0E }))
    }

    @Test
    fun byte4Bit0IsWeightBit16() {
        // 67.096 kg = 0x10618 -> [2..3] = 18 06，byte4 = 09；校验 = sum([2..18]) & 0x1F
        val f = hex("AF 45 18 06 09 80 02 80 01 88 38 4B 00 00 00 00 00 00 51 00")
        f[19] = ((2..18).sumOf { f[it].toInt() and 0xFF } and 0x1F).toByte()
        val r = MultiScalePacketParser.parseAfuB1Af45(f)
        assertEquals(67.096, r!!.weightKg, 0.001)
        assertTrue(r.isStable)
    }

    @Test
    fun lightFramesReportZeroAndNeverLock() {
        // 0.66 kg, byte4 = 08, 已锁定 -> 仍按空载 0 kg、不锁定
        val f = hex("AF 45 94 02 08 80 02 80 01 88 38 4B 00 00 00 00 00 00 51 00")
        f[19] = ((2..18).sumOf { f[it].toInt() and 0xFF } and 0x1F).toByte()
        val r = MultiScalePacketParser.parseAfuB1Af45(f)
        assertEquals(0.0, r!!.weightKg, 0.0)
        assertFalse(r.isStable)
    }

    @Test
    fun recordFrameParsesWeightAndImpedance() {
        val recWithImp = MultiScalePacketParser.parseAfuB1Af45Record(hex(RECORD))
        assertNotNull(recWithImp)
        assertEquals(61.50, recWithImp!!.weightKg, 0.001)
        assertTrue(recWithImp.isLocked)
        assertEquals(563.0, recWithImp.impedanceOhm!!, 0.001)

        // 80.10 kg（byte9 bit0 = 1 进位），无阻抗（[13..14] = 00 00）
        val recNoImp = MultiScalePacketParser.parseAfuB1Af45Record(
            hex("AF 45 00 ED 04 F7 6A E4 38 09 80 00 01 00 00 00 00 00 54 0C")
        )
        assertNotNull(recNoImp)
        assertEquals(80.10, recNoImp!!.weightKg, 0.001)
        assertTrue(recNoImp.isLocked)
        assertNull(recNoImp.impedanceOhm)
    }

    // ── 0x52 体成分（阻抗）结果帧 ─────────────────────────────────────────
    // 2026-12-13 真机抓包（Xiaomi 25113PN0EC / AFU-BH-TZ-B1 / 固件 2.1.2，通知特征 AF000003）：
    // 体重锁定约 5 秒后秤补发一帧 0x52，阻抗在小端 [4..5]，两次测量 42 秒间隔、相差 3Ω。

    /** 60.65 kg 锁定后 5.0s：0x0220 = 544 Ω。 */
    private val IMPEDANCE_1 = "AF 45 01 00 20 02 00 00 00 00 00 00 00 00 00 00 00 00 52 15"

    /** 60.65 kg 锁定后 5.0s（第二次称重）：0x021D = 541 Ω。 */
    private val IMPEDANCE_2 = "AF 45 01 00 1D 02 00 00 00 00 00 00 00 00 00 00 00 00 52 12"

    @Test
    fun impedanceFrameIsParsedWithRealImpedance() {
        val r = MultiScalePacketParser.parseNotification(
            hex(IMPEDANCE_1), "AF000003-9F2D-4C8A-8D6F-6A7B45F90000"
        )
        assertNotNull(r)
        assertEquals(MultiScalePacketParser.PROTOCOL_AFU_B1_AF45, r!!.protocolName)
        assertEquals(544.0, r.impedanceOhm!!, 0.001)
        assertTrue(r.isStable)
        // 阻抗帧不带体重，交由已锁定的体重合并，因此 weightKg 必须为 0
        assertEquals(0.0, r.weightKg, 0.001)

        val second = MultiScalePacketParser.parseAfuB1Af45Impedance(hex(IMPEDANCE_2))
        assertNotNull(second)
        assertEquals(541.0, second!!.impedanceOhm!!, 0.001)
        // 两帧同属 AF45 帧族，不能污染体重帧的解析
        assertNull(MultiScalePacketParser.parseAfuB1Af45(hex(IMPEDANCE_1)))
    }

    @Test
    fun impedanceFrameRejectsOutOfRangeAndBadChecksum() {
        // [4..5] 置 0（空载/无阻抗）→ 不能产出阻抗
        val zero = hex(IMPEDANCE_1).also {
            it[4] = 0x00
            it[5] = 0x00
            it[19] = ((2..18).sumOf { i -> it[i].toInt() and 0xFF } and 0x1F).toByte()
        }
        assertNull(MultiScalePacketParser.parseAfuB1Af45Impedance(zero))
        assertNull(
            MultiScalePacketParser.parseNotification(
                zero, "AF000003-9F2D-4C8A-8D6F-6A7B45F90000"
            )
        )

        // 校验位错误 → 整帧拒绝
        val badChecksum = hex(IMPEDANCE_1).also { it[19] = it[19].inc() }
        assertNull(MultiScalePacketParser.parseAfuB1Af45Impedance(badChecksum))
    }

    @Test
    fun impedanceFrameIsStableForGate() {
        // 阻抗必须带稳定标志，才能通过 ImpedanceGate（体重已锁定时 frameWeight=0 也可接受）
        val r = MultiScalePacketParser.parseAfuB1Af45Impedance(hex(IMPEDANCE_1))!!
        assertTrue(ImpedanceGate.accept(r.impedanceOhm!!, r.isStable, r.weightKg, 60.65))
        // 未锁定时不应采信（例如空载/复位帧）
        assertFalse(ImpedanceGate.accept(r.impedanceOhm!!, false, r.weightKg, 60.65))
    }

    // ── 影响面回归：0x52 规则不得影响其它型号 / 其它帧型 ────────────────────

    @Test
    fun acProtocolFramesAreNotTreatedAsB1Impedance() {
        // AC 帧族（AFU-WL-TZ-A1 等）：20 字节且 byte[18] 恰为 0x52，但帧头是 0xAC，
        // 绝不能被 0x52 阻抗规则命中；该帧 weight 高字节非法（0x00），应整体解析为 null。
        val acLike = hex("AC 29 02 00 01 C3 01 9A 01 80 69 5A E0 00 00 00 00 29 52 04")
        assertNull(MultiScalePacketParser.parseAfuB1Af45Impedance(acLike))
        assertNull(MultiScalePacketParser.parseNotification(acLike, "0000FFB2-0000-1000-8000-00805F9B34FB"))

        // 反证：0x52 帧换成 AC 帧头后，原来的 A1 D6 阻抗解析路径依旧只认 D6/AC 帧
        val acD6 = hex("AC 29 02 00 01 C3 01 9A 01 80 69 5A E0 00 00 00 00 29 D6 04")
        assertNull(MultiScalePacketParser.parseAfuB1Af45Impedance(acD6))
    }

    @Test
    fun otherAf45TypesStillProduceNoMeasurement() {
        // AF45 帧族里除 0x51（体重）与 0x52（阻抗）外的类型，行为必须与修复前一致：合法但不产出数据
        val unknown = hex("AF 45 01 00 20 02 00 00 00 00 00 00 00 00 00 00 00 00 53 00")
        unknown[19] = ((2..18).sumOf { i -> unknown[i].toInt() and 0xFF } and 0x1F).toByte()
        assertNull(MultiScalePacketParser.parseAfuB1Af45Impedance(unknown))
        assertNull(MultiScalePacketParser.parseNotification(unknown, null))
        assertNull(MultiScalePacketParser.parseNotification(unknown, null, ScaleModel.AFU_PROTOCOL))

        // 0x51 体重帧行为不变：仍是体重、仍无阻抗
        val weight = MultiScalePacketParser.parseAfuB1Af45(hex(measuring[0].first))
        assertNotNull(weight)
        assertEquals(53.35, weight!!.weightKg, 0.001)
        assertNull(weight.impedanceOhm)
    }
}
