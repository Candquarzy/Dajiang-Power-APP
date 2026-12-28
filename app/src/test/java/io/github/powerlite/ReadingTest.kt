package io.github.powerlite

import org.junit.Assert.*
import org.junit.Test

class ReadingTest {
    private val base = listOf("DJI Power 1000 V2", "已连接", "61%", "剩余可用时间", "2 h 30 min", "25.1°C")

    @Test fun distinguishesTotalAndAcAndMissingPorts() {
        val fields = base + listOf("总输出","180 W","AC","151 W","USB","-- W","0 W","22 W","-- W","-- W","-- W","SDC","SDC")
        val sample = parseReading(fields, 10)!!
        assertTrue(sample.output)
        assertEquals(180, sample.watts)
        assertEquals(151, sample.ac)
        assertEquals(listOf(null,0,22,null),sample.usb)
        assertEquals(listOf(null,null),sample.sdc)
    }

    @Test fun inputOnlyAndNoBattery() {
        val sample = parseReading(listOf("DJI Power 1000 V2","已连接","总输入","0 W","AC","0 W","14 W","-- W","SDC","SDC"))!!
        assertFalse(sample.output)
        assertNull(sample.battery)
        assertEquals(0, sample.watts)
        assertEquals(listOf(14,null), sample.sdc)
    }

    @Test fun rejectAmbiguousAndOffline() {
        assertNull(parseReading(base + listOf("总输出","-- W")))
        assertNull(parseReading(base + listOf("总输入","1 W","总输出","2 W")))
        assertNull(parseReading(base.minus("已连接") + listOf("总输入","45 W")))
        assertNull(parseReading(base.minus("DJI Power 1000 V2") + listOf("总输出","45 W")))
    }
}
