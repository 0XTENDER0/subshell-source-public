package io.github.brealorg.subshell.backup.sync

import io.github.brealorg.subshell.backup.PortableCommunityMute
import io.github.brealorg.subshell.backup.PortableUserTag
import io.github.brealorg.subshell.ui.PortableBackupState
import io.github.brealorg.subshell.ui.SubshellSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SYNC01_DEVICES_KEEP_IN_STEP_THROUGH_THE_BACKUP_FOLDER_V1: the merge rules, two devices over one folder. */
class Sync01MergeTest {
    private val all = SyncModule.entries.toSet()
    private val day = 24L * 60L * 60L * 1_000L

    private fun state(
        hidden: Map<String, Set<String>> = emptyMap(),
        mutes: Map<String, List<PortableCommunityMute>> = emptyMap(),
        tags: Map<String, Map<String, PortableUserTag>> = emptyMap(),
    ) = PortableBackupState(
        settings = SubshellSettings(),
        joinedCommunityIdsByAccount = emptyMap(),
        favoriteCommunityNamesByAccount = emptyMap(),
        favoriteCustomFeedPathsByAccount = emptyMap(),
        hiddenCommunityNamesByAccount = hidden,
        communityMutesByAccount = mutes,
        postComposerDraftsByAccount = emptyMap(),
        moderatorSavedResponses = emptyList(),
        userTagsByAccount = tags,
    )

    /** One device: its lists, and what its own file in the folder says. */
    private class Device(val id: String, var lists: PortableBackupState, var file: SyncFile? = null)

    private fun sync(device: Device, others: List<Device>, now: Long, modules: Set<SyncModule> = all) {
        val current = syncItemsOf(device.lists, modules)
        val known = device.file?.records?.associateBy { it.key }.orEmpty()
        val mine = localChanges(current, known, now, device.id)
        val merged = mergeSyncRecords(known.values + mine + others.mapNotNull { it.file }.flatMap { it.records }, now)
        val lists = syncedLists(current, merged, modules)
        device.lists = device.lists.copy(
            hiddenCommunityNamesByAccount = lists.hiddenCommunityNamesByAccount ?: device.lists.hiddenCommunityNamesByAccount,
            communityMutesByAccount = lists.communityMutesByAccount ?: device.lists.communityMutesByAccount,
            userTagsByAccount = lists.userTagsByAccount ?: device.lists.userTagsByAccount,
        )
        device.file = SyncFile(device.id, device.id, now, ownRecordsToWrite(merged))
    }

    @Test
    fun theFirstSyncJoinsBothAndDeletesNothing() {
        val a = Device("a", state(hidden = mapOf("reddit:me" to setOf("cats"))))
        val b = Device("b", state(hidden = mapOf("reddit:me" to setOf("dogs"))))
        sync(a, listOf(b), now = 1_000)
        sync(b, listOf(a), now = 2_000)
        sync(a, listOf(b), now = 3_000)
        assertEquals(setOf("cats", "dogs"), a.lists.hiddenCommunityNamesByAccount["reddit:me"])
        assertEquals(setOf("cats", "dogs"), b.lists.hiddenCommunityNamesByAccount["reddit:me"])
    }

    @Test
    fun aRemovalOnOneDeviceReachesTheOtherEvenWhenItEmptiesTheAccount() {
        val a = Device("a", state(hidden = mapOf("reddit:me" to setOf("cats"))))
        val b = Device("b", state())
        sync(a, listOf(b), now = 1_000)
        sync(b, listOf(a), now = 2_000)
        assertEquals(setOf("cats"), b.lists.hiddenCommunityNamesByAccount["reddit:me"])
        a.lists = a.lists.copy(hiddenCommunityNamesByAccount = mapOf("reddit:me" to emptySet()))
        sync(a, listOf(b), now = 3_000)
        sync(b, listOf(a), now = 4_000)
        assertEquals(emptySet<String>(), b.lists.hiddenCommunityNamesByAccount["reddit:me"])
    }

    @Test
    fun theLaterChangeWinsAndTheSameInstantGoesToTheHigherDevice() {
        val tag = { note: String -> mapOf("reddit:me" to mapOf("spez" to PortableUserTag("x", "red", note))) }
        val a = Device("a", state(tags = tag("first")))
        val b = Device("b", state())
        sync(a, listOf(b), now = 1_000)
        sync(b, listOf(a), now = 2_000)
        a.lists = a.lists.copy(userTagsByAccount = tag("from a"))
        b.lists = b.lists.copy(userTagsByAccount = tag("from b"))
        sync(a, listOf(b), now = 5_000)
        sync(b, listOf(a), now = 6_000) // b's change is stamped later
        sync(a, listOf(b), now = 7_000)
        assertEquals("from b", a.lists.userTagsByAccount.getValue("reddit:me").getValue("spez").note)
        val key = SyncKey(SyncModule.USER_TAGS, "reddit:me", "spez")
        val tie = mergeSyncRecords(listOf(SyncRecord(key, "\"1\"", 10, "a"), SyncRecord(key, "\"2\"", 10, "b")), now = 10)
        assertEquals("b", tie.getValue(key).deviceId)
    }

    @Test
    fun aMuteKeepsItsExpiry() {
        val a = Device("a", state(mutes = mapOf("reddit:me" to listOf(PortableCommunityMute("news", 99L)))))
        val b = Device("b", state())
        sync(a, listOf(b), now = 1_000)
        sync(b, listOf(a), now = 2_000)
        assertEquals(listOf(PortableCommunityMute("news", 99L)), b.lists.communityMutesByAccount["reddit:me"])
    }

    @Test
    fun aTombstoneIsKeptNinetyDays() {
        val key = SyncKey(SyncModule.HIDDEN_COMMUNITIES, "reddit:me", "cats")
        val tomb = SyncRecord(key, null, updatedAt = 0, deviceId = "a")
        assertTrue(key in mergeSyncRecords(listOf(tomb), now = 89 * day))
        assertFalse(key in mergeSyncRecords(listOf(tomb), now = 91 * day))
    }

    @Test
    fun aModuleThatDoesNotSyncHereIsLeftAlone() {
        val a = Device("a", state(hidden = mapOf("reddit:me" to setOf("cats"))))
        val b = Device("b", state(hidden = mapOf("reddit:me" to setOf("mine"))))
        sync(a, listOf(b), now = 1_000)
        sync(b, listOf(a), now = 2_000, modules = all - SyncModule.HIDDEN_COMMUNITIES)
        assertEquals(setOf("mine"), b.lists.hiddenCommunityNamesByAccount["reddit:me"])
    }

    @Test
    fun theFileRoundTripsAndAnUnreadableOneIsSkipped() {
        val record = SyncRecord(SyncKey(SyncModule.COMMUNITY_MUTES, "reddit:me", "news"), "{\"expiresAt\":5}", 7, "a")
        val tomb = SyncRecord(SyncKey(SyncModule.HIDDEN_COMMUNITIES, "reddit:me", "cats"), null, 8, "b")
        val file = SyncFile("a", "Pixel", 9, listOf(record, tomb))
        val read = decodeSyncFileOrNull(encodeSyncFile(file))!!
        assertEquals(setOf(record, tomb), read.records.toSet())
        assertEquals("Pixel", read.deviceLabel)
        assertNull(decodeSyncFileOrNull("{\"schema\":2,\"deviceId\":\"x\",\"records\":[]}"))
        assertNull(decodeSyncFileOrNull("{ not json"))
    }

    @Test
    fun theCountsSayWhatASyncWouldChange() {
        val current = syncItemsOf(state(hidden = mapOf("reddit:me" to setOf("cats", "old"))), all)
        val merged = mergeSyncRecords(
            current.map { (k, v) -> SyncRecord(k, v, 1, "a") } +
                SyncRecord(SyncKey(SyncModule.HIDDEN_COMMUNITIES, "reddit:me", "new"), "{}", 2, "b") +
                SyncRecord(SyncKey(SyncModule.HIDDEN_COMMUNITIES, "reddit:me", "old"), null, 3, "b"),
            now = 4,
        )
        assertEquals(mapOf(SyncModule.HIDDEN_COMMUNITIES to SyncCount(added = 1, removed = 1, changed = 0)), syncCounts(current, merged))
    }
}
