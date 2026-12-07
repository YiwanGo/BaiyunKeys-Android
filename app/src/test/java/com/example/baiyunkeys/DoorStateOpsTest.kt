package com.example.baiyunkeys

import com.example.baiyunkeys.core.DoorConfig
import com.example.baiyunkeys.core.DoorState
import com.example.baiyunkeys.core.cacheDevice
import com.example.baiyunkeys.core.clearDeviceCache
import com.example.baiyunkeys.core.delete
import com.example.baiyunkeys.core.merge
import com.example.baiyunkeys.core.save
import com.example.baiyunkeys.core.select
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 门禁列表的增删改。参数全是假的。 */
class DoorStateOpsTest {

    private val home = DoorConfig(
        id = "door_home",
        name = "家",
        mac = "AA:BB:CC:DD:EE:FF",
        key = "0123456789ABCDEF",
        bluetoothName = "BY44C49056B",
    )

    private val office = DoorConfig(
        id = "door_office",
        name = "公司",
        mac = "11:22:33:44:55:66",
        key = "FEDCBA9876543210",
        bluetoothName = "BY1234567890",
    )

    // ---- save ----

    @Test
    fun saveAppendsAndSelects() {
        val state = DoorState().save(home)

        assertEquals(1, state.items.size)
        assertEquals("door_home", state.currentID)
        assertEquals(home.id, state.current?.id)
    }

    @Test
    fun saveNormalisesFields() {
        val messy = home.copy(name = "  家  ", mac = "aabbccddeeff", bluetoothName = " by1 ")
        val saved = DoorState().save(messy).items[0]

        assertEquals("家", saved.name)
        assertEquals("AA:BB:CC:DD:EE:FF", saved.mac)
        assertEquals("BY1", saved.bluetoothName)
    }

    @Test
    fun saveUpdatesInPlaceByIdWithoutGrowingList() {
        val state = DoorState().save(home).save(office).save(home.copy(name = "老家"))

        assertEquals(2, state.items.size)
        assertEquals("老家", state.items.first { it.id == "door_home" }.name)
        assertEquals("door_home", state.currentID)
    }

    @Test
    fun saveKeepsDeviceCacheWhenKeyParamsUnchanged() {
        val state = DoorState()
            .save(home)
            .cacheDevice("A9:FE:27:CF:BF:5F", "door_home")
            .save(home.copy(name = "改个名"))

        assertEquals("A9:FE:27:CF:BF:5F", state.items[0].cachedDeviceAddress)
    }

    /**
     * iOS 这里漏了 else 分支：改完 MAC 仍会沿用旧缓存，下次开锁先去直连一台
     * 已经不对的设备，白等一次连接超时。网页是对的，安卓跟网页。
     */
    @Test
    fun saveClearsDeviceCacheWhenMacChanges() {
        val state = DoorState()
            .save(home)
            .cacheDevice("A9:FE:27:CF:BF:5F", "door_home")
            .save(home.copy(mac = "99:88:77:66:55:44"))

        assertNull(state.items[0].cachedDeviceAddress)
    }

    @Test
    fun saveClearsDeviceCacheWhenBluetoothNameChanges() {
        val state = DoorState()
            .save(home)
            .cacheDevice("A9:FE:27:CF:BF:5F", "door_home")
            .save(home.copy(bluetoothName = "BYOTHER1234"))

        assertNull(state.items[0].cachedDeviceAddress)
    }

    @Test
    fun newDoorNeverInheritsCache() {
        val withCache = office.copy(cachedDeviceAddress = "A9:FE:27:CF:BF:5F")
        assertNull(DoorState().save(withCache).items[0].cachedDeviceAddress)
    }

    // ---- delete / select ----

    @Test
    fun deleteFallsBackToFirstWhenCurrentRemoved() {
        val state = DoorState().save(home).save(office).delete("door_office")

        assertEquals(1, state.items.size)
        assertEquals("door_home", state.currentID)
    }

    @Test
    fun deleteKeepsSelectionWhenOtherRemoved() {
        val state = DoorState().save(office).save(home).delete("door_office")

        assertEquals("door_home", state.currentID)
    }

    @Test
    fun deleteLastLeavesNothingSelected() {
        val state = DoorState().save(home).delete("door_home")

        assertEquals(0, state.items.size)
        assertNull(state.currentID)
        assertNull(state.current)
    }

    @Test
    fun selectIgnoresUnknownId() {
        val state = DoorState().save(home).save(office).select("door_nope")
        assertEquals("door_office", state.currentID)
    }

    @Test
    fun selectSwitchesCurrent() {
        val state = DoorState().save(home).save(office).select("door_home")
        assertEquals("door_home", state.current?.id)
    }

    /** currentID 指向一条不存在的门禁时，退回列表第一条而不是返回 null。 */
    @Test
    fun currentFallsBackToFirstWhenIdDangling() {
        val state = DoorState(currentID = "door_gone", items = listOf(home, office))
        assertEquals("door_home", state.current?.id)
    }

    // ---- cache ----

    @Test
    fun cacheDeviceIsIdempotentAndScoped() {
        val base = DoorState().save(home).save(office)
        val cached = base.cacheDevice("A9:FE:27:CF:BF:5F", "door_home")

        assertEquals("A9:FE:27:CF:BF:5F", cached.items.first { it.id == "door_home" }.cachedDeviceAddress)
        assertNull(cached.items.first { it.id == "door_office" }.cachedDeviceAddress)
        assertEquals(cached, cached.cacheDevice("A9:FE:27:CF:BF:5F", "door_home"))
    }

    @Test
    fun clearDeviceCacheRemovesOnlyThatDoor() {
        val state = DoorState().save(home).save(office)
            .cacheDevice("A9:FE:27:CF:BF:5F", "door_home")
            .cacheDevice("11:11:11:11:11:11", "door_office")
            .clearDeviceCache("door_home")

        assertNull(state.items.first { it.id == "door_home" }.cachedDeviceAddress)
        assertEquals("11:11:11:11:11:11", state.items.first { it.id == "door_office" }.cachedDeviceAddress)
    }

    @Test
    fun cacheOperationsIgnoreUnknownId() {
        val state = DoorState().save(home)
        assertEquals(state, state.cacheDevice("A9:FE:27:CF:BF:5F", "door_nope"))
        assertEquals(state, state.clearDeviceCache("door_nope"))
    }

    // ---- merge ----

    @Test
    fun mergeSelectsFirstWhenNothingSelectedYet() {
        val (state, added) = DoorState().merge(listOf(home, office))

        assertEquals(2, added)
        assertEquals(2, state.items.size)
        assertEquals(state.items[0].id, state.currentID)
    }

    @Test
    fun mergeKeepsExistingSelection() {
        val base = DoorState().save(home)
        val (state, added) = base.merge(listOf(office))

        assertEquals(1, added)
        assertEquals("door_home", state.currentID)
    }

    @Test
    fun mergeDeduplicatesAgainstStoredDoors() {
        val base = DoorState().save(home)
        val (state, added) = base.merge(listOf(home.copy(id = "door_elsewhere")))

        assertEquals(0, added)
        assertEquals(1, state.items.size)
    }
}
