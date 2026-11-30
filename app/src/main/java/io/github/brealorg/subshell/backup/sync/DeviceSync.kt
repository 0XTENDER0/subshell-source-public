package io.github.brealorg.subshell.backup.sync

import io.github.brealorg.subshell.backup.PortableCommunityMute
import io.github.brealorg.subshell.backup.PortableModeratorSavedResponse
import io.github.brealorg.subshell.backup.PortableUserTag
import io.github.brealorg.subshell.ui.PortableBackupState
import io.github.brealorg.subshell.data.search.savedSearchOrderOrNull
import io.github.brealorg.subshell.ui.SavedSearch
import io.github.brealorg.subshell.ui.SearchArea
import io.github.brealorg.subshell.ui.SearchScope
import io.github.brealorg.subshell.ui.identityKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/*
 * SYNC01_DEVICES_KEEP_IN_STEP_THROUGH_THE_BACKUP_FOLDER_V1 (owner 2026-11-22, design note
 * worklog/sync/design.md): two or more devices keep the same portable lists in step through
 * the backup folder, without a server and without changing the backup format. Each device
 * writes only its own `<deviceId>.subshell-sync.json` and reads the others'. Per item, the
 * latest change wins; a deletion is kept 90 days as a tombstone. The device's own file is
 * its memory of what it last agreed on, so a change is found by comparing the current state
 * with it, without a hook in every action.
 */

internal const val SYNC_FILE_SUFFIX = ".subshell-sync.json"
internal const val SYNC_SCHEMA = 1
internal const val SYNC_TOMBSTONE_KEEP_MS = 90L * 24L * 60L * 60L * 1_000L
internal const val SYNC_FILE_MAX_CHARS = 4_000_000

/** The lists that sync (v1). Settings, drafts and what Reddit holds do not. */
internal enum class SyncModule(val wire: String) {
    HIDDEN_COMMUNITIES("hiddenCommunities"),
    COMMUNITY_MUTES("communityMutes"),
    FAVORITE_COMMUNITIES("favoriteCommunities"),
    FAVORITE_CUSTOM_FEEDS("favoriteCustomFeeds"),
    WATCHED_COMMUNITIES("watchedCommunities"),
    USER_TAGS("userTags"),
    SAVED_SEARCHES("savedSearches"),
    MODERATOR_RESPONSES("moderatorResponses"),
    ;

    companion object {
        fun fromWire(wire: String): SyncModule? = entries.firstOrNull { it.wire == wire }
    }
}

internal data class SyncKey(val module: SyncModule, val account: String, val key: String) {
    val scope: SyncScope get() = SyncScope(module, account)
}

/**
 * SYNC02_A_DEVICE_SYNCS_ONLY_WHAT_IT_HOLDS_V1: one list of one account. A device syncs the
 * scopes it holds (a list whose privacy switch is on, an account signed in here) and leaves
 * every other scope alone: it neither takes others' records for it nor deletes them.
 */
internal data class SyncScope(val module: SyncModule, val account: String)

/**
 * SYNC02_FIRST_SYNC_LOCAL_DATA_IS_OLDEST_V1: a scope's first sync dates this device's items at
 * the start of time, so anything another device holds, changed or deleted wins over them.
 */
internal const val FIRST_SYNC_UPDATED_AT = 0L

internal data class SyncRecord(
    val key: SyncKey,
    /** The item as compact JSON; null for a tombstone. */
    val value: String?,
    val updatedAt: Long,
    val deviceId: String,
) {
    val deleted: Boolean get() = value == null
}

internal data class SyncFile(
    val deviceId: String,
    val deviceLabel: String,
    val writtenAt: Long,
    val records: List<SyncRecord>,
    /** The scopes this file speaks for; null in a file from before SYNC02 (read from its records). */
    val scopes: Set<SyncScope>? = null,
) {
    val coveredScopes: Set<SyncScope> get() = scopes ?: records.mapTo(HashSet()) { it.key.scope }
}

private val syncJson = Json { ignoreUnknownKeys = true }

// ---- the file -------------------------------------------------------------------------

internal fun encodeSyncFile(file: SyncFile): String = buildJsonObject {
    put("schema", SYNC_SCHEMA)
    put("deviceId", file.deviceId)
    put("deviceLabel", file.deviceLabel)
    put("writtenAt", file.writtenAt)
    file.scopes?.let { scopes ->
        put(
            "scopes",
            buildJsonArray {
                scopes.sortedWith(compareBy({ it.module.ordinal }, { it.account })).forEach { scope ->
                    add(buildJsonObject { put("module", scope.module.wire); put("account", scope.account) })
                }
            },
        )
    }
    put(
        "records",
        buildJsonArray {
            file.records.sortedWith(compareBy({ it.key.module.ordinal }, { it.key.account }, { it.key.key })).forEach { record ->
                add(
                    buildJsonObject {
                        put("module", record.key.module.wire)
                        put("account", record.key.account)
                        put("key", record.key.key)
                        if (record.value == null) put("deleted", true) else put("value", record.value)
                        put("updatedAt", record.updatedAt)
                        put("deviceId", record.deviceId)
                    },
                )
            }
        },
    )
}.toString()

/** A file this build cannot read (damaged, foreign, a newer schema) is null: it is skipped, never acted on. */
internal fun decodeSyncFileOrNull(text: String): SyncFile? = runCatching {
    val root = syncJson.parseToJsonElement(text).jsonObject
    if (root["schema"]?.jsonPrimitive?.int != SYNC_SCHEMA) return null
    val deviceId = root["deviceId"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) ?: return null
    val records = root["records"]?.jsonArray.orEmpty().mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val module = SyncModule.fromWire(item["module"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null)
            ?: return@mapNotNull null
        val account = item["account"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val key = item["key"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        val updatedAt = item["updatedAt"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
        val deleted = item["deleted"]?.jsonPrimitive?.booleanOrNull == true
        val value = if (deleted) null else (item["value"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null)
        SyncRecord(
            key = SyncKey(module, account, key),
            value = value,
            updatedAt = updatedAt,
            deviceId = item["deviceId"]?.jsonPrimitive?.contentOrNull ?: deviceId,
        )
    }
    val scopes = (root["scopes"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val module = SyncModule.fromWire(item["module"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null)
            ?: return@mapNotNull null
        SyncScope(module, item["account"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null)
    }?.toSet()
    SyncFile(
        deviceId = deviceId,
        deviceLabel = root["deviceLabel"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        writtenAt = root["writtenAt"]?.jsonPrimitive?.longOrNull ?: 0L,
        records = records,
        scopes = scopes,
    )
}.getOrNull()

// ---- items of the current state ----------------------------------------------------------

private fun presence(): String = "{}"

private fun muteValue(mute: PortableCommunityMute): String =
    buildJsonObject { mute.expiresAtEpochMillis?.let { put("expiresAt", it) } }.toString()

private fun tagValue(tag: PortableUserTag): String =
    buildJsonObject { put("label", tag.label); put("color", tag.color); put("note", tag.note) }.toString()

private fun searchValue(search: SavedSearch): String = buildJsonObject {
    put("query", search.query)
    put("scope", search.scope.name)
    put("area", search.area.name)
    search.community?.let { put("community", it) }
    // SEARCHAUDIT01_A_SAVED_SEARCH_KEEPS_ITS_ORDER_V1
    search.order?.let { order ->
        put("sort", order.sort.name)
        put("time", order.effectiveTimePeriod.name)
    }
}.toString()

private fun responseValue(response: PortableModeratorSavedResponse): String = buildJsonObject {
    put("title", response.title)
    put("body", response.body)
    put("updatedAt", response.updatedAtEpochMs)
}.toString()

/** Account-wide items have no account; the device-wide moderator responses use "". */
internal const val DEVICE_WIDE_ACCOUNT = ""

internal fun syncItemsOf(state: PortableBackupState, modules: Set<SyncModule>): Map<SyncKey, String> = buildMap {
    fun names(module: SyncModule, byAccount: Map<String, Set<String>>) {
        if (module !in modules) return
        byAccount.forEach { (account, names) -> names.forEach { put(SyncKey(module, account, it), presence()) } }
    }
    names(SyncModule.HIDDEN_COMMUNITIES, state.hiddenCommunityNamesByAccount)
    names(SyncModule.FAVORITE_COMMUNITIES, state.favoriteCommunityNamesByAccount)
    names(SyncModule.FAVORITE_CUSTOM_FEEDS, state.favoriteCustomFeedPathsByAccount)
    names(SyncModule.WATCHED_COMMUNITIES, state.watchedCommunityNamesByAccount)
    if (SyncModule.COMMUNITY_MUTES in modules) {
        state.communityMutesByAccount.forEach { (account, mutes) ->
            mutes.forEach { put(SyncKey(SyncModule.COMMUNITY_MUTES, account, it.communityName), muteValue(it)) }
        }
    }
    if (SyncModule.USER_TAGS in modules) {
        state.userTagsByAccount.forEach { (account, tags) ->
            tags.forEach { (user, tag) -> put(SyncKey(SyncModule.USER_TAGS, account, user), tagValue(tag)) }
        }
    }
    if (SyncModule.SAVED_SEARCHES in modules) {
        state.savedSearchesByAccount.forEach { (account, searches) ->
            searches.forEach { put(SyncKey(SyncModule.SAVED_SEARCHES, account, it.identityKey()), searchValue(it)) }
        }
    }
    if (SyncModule.MODERATOR_RESPONSES in modules) {
        state.moderatorSavedResponses.forEach {
            put(SyncKey(SyncModule.MODERATOR_RESPONSES, DEVICE_WIDE_ACCOUNT, it.id), responseValue(it))
        }
    }
}

/**
 * SYNC02_A_DEVICE_SYNCS_ONLY_WHAT_IT_HOLDS_V1: the scopes this device holds: each switched-on
 * list for each account the capture covers here (it lists every account known on this device,
 * with or without items), and the device-wide moderator responses.
 */
internal fun syncScopesOf(state: PortableBackupState, modules: Set<SyncModule>): Set<SyncScope> = buildSet {
    fun accounts(module: SyncModule, byAccount: Map<String, *>) {
        if (module in modules) byAccount.keys.forEach { add(SyncScope(module, it)) }
    }
    accounts(SyncModule.HIDDEN_COMMUNITIES, state.hiddenCommunityNamesByAccount)
    accounts(SyncModule.FAVORITE_COMMUNITIES, state.favoriteCommunityNamesByAccount)
    accounts(SyncModule.FAVORITE_CUSTOM_FEEDS, state.favoriteCustomFeedPathsByAccount)
    accounts(SyncModule.WATCHED_COMMUNITIES, state.watchedCommunityNamesByAccount)
    accounts(SyncModule.COMMUNITY_MUTES, state.communityMutesByAccount)
    accounts(SyncModule.USER_TAGS, state.userTagsByAccount)
    accounts(SyncModule.SAVED_SEARCHES, state.savedSearchesByAccount)
    if (SyncModule.MODERATOR_RESPONSES in modules) add(SyncScope(SyncModule.MODERATOR_RESPONSES, DEVICE_WIDE_ACCOUNT))
}

// ---- finding changes and merging -----------------------------------------------------------

/**
 * What changed here since this device last agreed with the folder ([known], from its own
 * file): a new or different item is a record at [now], an item that is gone a tombstone at
 * [now]. With nothing known (the first sync), nothing is deleted.
 */
internal fun localChanges(
    current: Map<SyncKey, String>,
    known: Map<SyncKey, SyncRecord>,
    now: Long,
    deviceId: String,
): List<SyncRecord> = buildList {
    current.forEach { (key, value) ->
        val before = known[key]
        if (before == null || before.value != value) add(SyncRecord(key, value, now, deviceId))
    }
    known.values.forEach { record ->
        if (!record.deleted && record.key !in current) add(SyncRecord(record.key, null, now, deviceId))
    }
}

/**
 * Per key the latest change wins; on the same instant the higher device id, so every device agrees.
 * SYNC02_A_DELETION_IS_KEPT_UNTIL_EVERY_DEVICE_WROTE_AFTER_IT_V1: a tombstone goes only when it is
 * older than 90 days and every other device's file ([peerWrittenAt]) was written after it, so a
 * file left by a device that no longer syncs cannot bring the item back.
 */
internal fun mergeSyncRecords(
    records: Iterable<SyncRecord>,
    now: Long,
    peerWrittenAt: Collection<Long> = emptyList(),
): Map<SyncKey, SyncRecord> {
    val winners = HashMap<SyncKey, SyncRecord>()
    records.forEach { record ->
        val held = winners[record.key]
        if (held == null || record.updatedAt > held.updatedAt ||
            (record.updatedAt == held.updatedAt && record.deviceId > held.deviceId)
        ) {
            winners[record.key] = record
        }
    }
    return winners.filterValues { record ->
        !record.deleted || now - record.updatedAt < SYNC_TOMBSTONE_KEEP_MS ||
            peerWrittenAt.any { writtenAt -> writtenAt <= record.updatedAt }
    }
}

/** The lists as the merged records say they should be, for the modules that change here. */
internal data class SyncedLists(
    val hiddenCommunityNamesByAccount: Map<String, Set<String>>? = null,
    val communityMutesByAccount: Map<String, List<PortableCommunityMute>>? = null,
    val favoriteCommunityNamesByAccount: Map<String, Set<String>>? = null,
    val favoriteCustomFeedPathsByAccount: Map<String, Set<String>>? = null,
    val watchedCommunityNamesByAccount: Map<String, Set<String>>? = null,
    val userTagsByAccount: Map<String, Map<String, PortableUserTag>>? = null,
    val savedSearchesByAccount: Map<String, List<SavedSearch>>? = null,
    val moderatorSavedResponses: List<PortableModeratorSavedResponse>? = null,
) {
    val changesSomething: Boolean
        get() = listOf(
            hiddenCommunityNamesByAccount, communityMutesByAccount, favoriteCommunityNamesByAccount,
            favoriteCustomFeedPathsByAccount, watchedCommunityNamesByAccount, userTagsByAccount,
            savedSearchesByAccount, moderatorSavedResponses,
        ).any { it != null }
}

/** How many items each module gains and loses here: the preview of a sync. */
internal data class SyncCount(val added: Int, val removed: Int, val changed: Int)

internal fun syncCounts(current: Map<SyncKey, String>, merged: Map<SyncKey, SyncRecord>): Map<SyncModule, SyncCount> {
    val live = merged.filterValues { !it.deleted }
    return SyncModule.entries.associateWith { module ->
        val now = current.filterKeys { it.module == module }
        val wanted = live.filterKeys { it.module == module }
        SyncCount(
            added = wanted.keys.count { it !in now },
            removed = now.keys.count { it !in wanted },
            changed = wanted.count { (key, record) -> now[key] != null && now[key] != record.value },
        )
    }.filterValues { it.added + it.removed + it.changed > 0 }
}

private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

/** The full lists of every module whose merged items differ from [current]; others stay null (unchanged). */
internal fun syncedLists(
    current: Map<SyncKey, String>,
    merged: Map<SyncKey, SyncRecord>,
    modules: Set<SyncModule>,
): SyncedLists {
    val live = merged.filterValues { !it.deleted }.mapValues { it.value.value!! }
    fun changed(module: SyncModule): Boolean =
        module in modules && current.filterKeys { it.module == module } != live.filterKeys { it.module == module }
    // An account that has items here now and none after the merge must be present and empty:
    // a missing account is "leave as it is" to the restore (BACKUP07), so the deletion would not apply.
    fun byAccount(module: SyncModule): Map<String, List<Map.Entry<SyncKey, String>>> {
        val grouped = live.filterKeys { it.module == module }.entries.groupBy({ it.key.account }, { it })
        val emptied = current.keys.filter { it.module == module }.map { it.account }.toSet() - grouped.keys
        return grouped + emptied.associateWith { emptyList() }
    }
    fun names(module: SyncModule): Map<String, Set<String>>? =
        if (!changed(module)) null else byAccount(module).mapValues { (_, items) -> items.mapTo(sortedSetOf()) { it.key.key } }
    fun obj(value: String): JsonObject = syncJson.parseToJsonElement(value).jsonObject
    return SyncedLists(
        hiddenCommunityNamesByAccount = names(SyncModule.HIDDEN_COMMUNITIES),
        favoriteCommunityNamesByAccount = names(SyncModule.FAVORITE_COMMUNITIES),
        favoriteCustomFeedPathsByAccount = names(SyncModule.FAVORITE_CUSTOM_FEEDS),
        watchedCommunityNamesByAccount = names(SyncModule.WATCHED_COMMUNITIES),
        communityMutesByAccount = if (!changed(SyncModule.COMMUNITY_MUTES)) null else
            byAccount(SyncModule.COMMUNITY_MUTES).mapValues { (_, items) ->
                items.sortedBy { it.key.key }.map { item ->
                    PortableCommunityMute(item.key.key, (obj(item.value)["expiresAt"] as? JsonPrimitive)?.longOrNull)
                }
            },
        userTagsByAccount = if (!changed(SyncModule.USER_TAGS)) null else
            byAccount(SyncModule.USER_TAGS).mapValues { (_, items) ->
                items.associate { item ->
                    val tag = obj(item.value)
                    item.key.key to PortableUserTag(tag.string("label").orEmpty(), tag.string("color").orEmpty(), tag.string("note").orEmpty())
                }
            },
        savedSearchesByAccount = if (!changed(SyncModule.SAVED_SEARCHES)) null else
            byAccount(SyncModule.SAVED_SEARCHES).mapValues { (_, items) ->
                items.sortedBy { it.key.key }.mapNotNull { item ->
                    val search = obj(item.value)
                    SavedSearch(
                        query = search.string("query") ?: return@mapNotNull null,
                        scope = runCatching { SearchScope.valueOf(search.string("scope").orEmpty()) }.getOrNull() ?: return@mapNotNull null,
                        area = runCatching { SearchArea.valueOf(search.string("area").orEmpty()) }.getOrNull() ?: return@mapNotNull null,
                        community = search.string("community"),
                        order = savedSearchOrderOrNull(search.string("sort"), search.string("time")),
                    )
                }
            },
        moderatorSavedResponses = if (!changed(SyncModule.MODERATOR_RESPONSES)) null else
            live.filterKeys { it.module == SyncModule.MODERATOR_RESPONSES }.map { (key, value) ->
                val response = obj(value)
                PortableModeratorSavedResponse(
                    id = key.key,
                    title = response.string("title").orEmpty(),
                    body = response.string("body").orEmpty(),
                    updatedAtEpochMs = (response["updatedAt"] as? JsonPrimitive)?.longOrNull ?: 0L,
                )
            }.sortedBy { it.updatedAtEpochMs },
    )
}

/** The device's records to write: every live winner and every kept tombstone. */
internal fun ownRecordsToWrite(merged: Map<SyncKey, SyncRecord>): List<SyncRecord> = merged.values.toList()
