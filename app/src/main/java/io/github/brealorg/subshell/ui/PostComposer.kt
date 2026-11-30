package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import io.github.brealorg.subshell.model.Community
import io.github.brealorg.subshell.model.GalleryItem
import io.github.brealorg.subshell.model.MediaFormat
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import java.net.URI
import java.util.UUID

// TRANSLATE14_COMPOSER_KINDS_HAVE_RESOURCES_V1: `label` stays the English
// code (stored drafts, mediaLabel); screens show `labelRes`.
enum class ComposerPostType(
    val label: String,
    @androidx.annotation.StringRes val labelRes: Int,
    @androidx.annotation.StringRes val untitledRes: Int,
) {
    TEXT("Text", io.github.brealorg.subshell.R.string.composer_type_text, io.github.brealorg.subshell.R.string.composer_untitled_text),
    LINK("Link", io.github.brealorg.subshell.R.string.composer_type_link, io.github.brealorg.subshell.R.string.composer_untitled_link),
    MEDIA("Media", io.github.brealorg.subshell.R.string.composer_type_media, io.github.brealorg.subshell.R.string.composer_untitled_media),
    // CROSSPOST01A1C_SOURCE_BOUND_DRAFT_TYPE_V1
    CROSSPOST("Crosspost", io.github.brealorg.subshell.R.string.composer_type_crosspost, io.github.brealorg.subshell.R.string.composer_untitled_crosspost),
    ;

    companion object {
        // Crosspost is entered from a source post, never a free-standing type toggle.
        val standaloneTypes: List<ComposerPostType> = listOf(TEXT, LINK, MEDIA)
    }
}

enum class ComposerInputMode(val label: String) {
    PLAIN("Write"),
    MARKDOWN("Markdown"),
}

enum class ComposerMediaKind(val label: String, @androidx.annotation.StringRes val labelRes: Int) {
    IMAGE("Photo", io.github.brealorg.subshell.R.string.media_label_photo),
    GIF("GIF", io.github.brealorg.subshell.R.string.media_label_gif),
    VIDEO("Video", io.github.brealorg.subshell.R.string.media_label_video),
}

@Immutable
data class ComposerMediaAttachment(
    val uri: String,
    val mimeType: String,
    val kind: ComposerMediaKind,
    val sourceLinkUri: String? = null,
    val caption: String = "",
    val outboundUrl: String = "",
)


internal fun ComposerMediaAttachment.isComposerVideoSource(): Boolean =
    kind == ComposerMediaKind.VIDEO ||
        (
            kind == ComposerMediaKind.GIF &&
                mimeType.trim().startsWith("video/", ignoreCase = true)
            )

internal fun ComposerMediaAttachment.isComposerVideoGif(): Boolean =
    isComposerVideoSource() && kind == ComposerMediaKind.GIF

@Immutable
data class ComposerFlairRichText(
    val elementType: String,
    val text: String? = null,
    val emojiRef: String? = null,
    val imageUrl: String? = null,
)

@Immutable
data class ComposerFlair(
    val templateId: String,
    val text: String,
    val editable: Boolean = false,
    val textColor: String? = null,
    val backgroundColor: String? = null,
    val richText: List<ComposerFlairRichText> = emptyList(),
)

internal const val COMPOSER_FLAIR_TEXT_MAX_LENGTH = 64
internal const val COMPOSER_GALLERY_MAX_ITEMS = 20
internal const val COMPOSER_GALLERY_CAPTION_MAX_LENGTH = 180
internal const val REDDIT_COMPOSER_GIF_MIME_TYPE = "image/gif"

internal fun reconcileComposerFlairSelection(
    selected: ComposerFlair,
    available: List<ComposerFlair>,
): ComposerFlair? {
    val current = available.firstOrNull { option ->
        option.templateId == selected.templateId
    } ?: return null
    val customText = selected.text.trim().takeIf { text ->
        current.editable &&
            selected.editable &&
            text.isNotEmpty() &&
            text.length <= COMPOSER_FLAIR_TEXT_MAX_LENGTH &&
            text != current.text
    }
    return if (customText == null) {
        current
    } else {
        current.copy(text = customText, richText = emptyList())
    }
}

enum class ComposerPostRequirementsStatus {
    NOT_CHECKED,
    LOADED,
    AUTHORIZATION_REQUIRED,
    UNAVAILABLE,
}

enum class ComposerSubmitPreflightAction {
    VALIDATE,
    AUTHORIZE,
    FALLBACK_TO_REDDIT,
}

@Immutable
data class ComposerCommunityPolicy(
    val community: String,
    val allowedPostTypes: Set<ComposerPostType> = ComposerPostType.standaloneTypes.toSet(),
    val titleMinLength: Int = 1,
    val titleMaxLength: Int = 300,
    val bodyAllowed: Boolean = true,
    val bodyRequired: Boolean = false,
    val bodyMinLength: Int = 0,
    val bodyMaxLength: Int = 40_000,
    val titleRequiredStrings: List<String> = emptyList(),
    val titleBlockedStrings: List<String> = emptyList(),
    val bodyRequiredStrings: List<String> = emptyList(),
    val bodyBlockedStrings: List<String> = emptyList(),
    val domainWhitelist: List<String> = emptyList(),
    val domainBlacklist: List<String> = emptyList(),
    val allowImages: Boolean = true,
    val allowGalleries: Boolean = true,
    val allowVideo: Boolean = true,
    val allowVideoGifs: Boolean = true,
    val flairRequired: Boolean = false,
    val flairOptions: List<ComposerFlair> = emptyList(),
    val flairOptionsLoaded: Boolean = false,
    val flairAuthorizationRequired: Boolean = false,
    val postRequirementsStatus: ComposerPostRequirementsStatus =
        ComposerPostRequirementsStatus.NOT_CHECKED,
    val loadedFromReddit: Boolean = false,
    // CROSSPOST01A1C_ACCOUNT_BOUND_DESTINATION_POLICY_V1
    val crosspostDestination: ComposerCrosspostDestination? = null,
) {
    fun allows(type: ComposerPostType): Boolean = type in allowedPostTypes

    companion object {
        fun local(community: String) = ComposerCommunityPolicy(community = community)
    }
}

enum class ComposerPolicyStatus {
    IDLE,
    LOADING,
    LOADED,
    UNAVAILABLE,
}

internal val COMPOSER_BODY_NOT_ALLOWED_MESSAGE: UiText =
    UiText.Resource(R.string.composer_this_community_doesn_t_allow_body_text)

@Immutable
data class ComposerPolicySnapshot(
    val community: String? = null,
    val status: ComposerPolicyStatus = ComposerPolicyStatus.IDLE,
    val policy: ComposerCommunityPolicy? = null,
    val revision: Long = 0L,
    // COMPOSERAUDIT01_A_COMMUNITY_POLICY_BELONGS_TO_ITS_ACCOUNT_V1: the account the
    // policy was read for; a screen uses it only while that account is active.
    val accountStableId: String? = null,
)

/** The snapshot when it was read for [activeAccountStableId] and [community], else null. */
internal fun ComposerPolicySnapshot.forAccountAndCommunity(
    activeAccountStableId: String?,
    community: String,
): ComposerPolicySnapshot? = takeIf {
    it.accountStableId == activeAccountStableId && it.community.equals(community, ignoreCase = true)
}

internal fun composerSubmitPreflightAction(
    policy: ComposerCommunityPolicy,
): ComposerSubmitPreflightAction = when (policy.postRequirementsStatus) {
    ComposerPostRequirementsStatus.LOADED -> ComposerSubmitPreflightAction.VALIDATE
    ComposerPostRequirementsStatus.AUTHORIZATION_REQUIRED ->
        ComposerSubmitPreflightAction.AUTHORIZE
    ComposerPostRequirementsStatus.NOT_CHECKED,
    ComposerPostRequirementsStatus.UNAVAILABLE,
    -> ComposerSubmitPreflightAction.FALLBACK_TO_REDDIT
}

enum class ComposerCommunitySearchStatus {
    IDLE,
    LOADING,
    LOADED,
    UNAVAILABLE,
}

enum class ComposerValidationField {
    COMMUNITY,
    TITLE,
    FLAIR,
    BODY,
    LINK,
    MEDIA,
    GENERAL,
}

@Immutable
data class ComposerValidationIssue(
    val field: ComposerValidationField,
    val message: UiText,
)


@Immutable
data class ComposerCommunityOption(
    val name: String,
    val title: String = "",
    val members: Long? = null,
    val iconImageUri: String? = null,
    val joined: Boolean = false,
    val favorite: Boolean = false,
)

// COMPOSER19_PICKER_OWN_COMMUNITIES_V1: with an empty search the picker shows
// the account's own communities (favourites, then joined); every cached
// community Subshell has merely seen (Popular, links) only shows as a match
// for what is typed. Signed out, the local list is shown whole as before.
// The picker's known list: the active account's Reddit subscriptions (joined)
// and every cached community, once each; local accounts keep their own
// joined ids. Names and icons come from the identity cache.
internal fun composerKnownCommunityOptions(
    cached: List<Community>,
    subscribed: List<Community>,
    joinedIds: Collection<String>,
    isFavorite: (String) -> Boolean,
    identity: (String) -> Community,
): List<ComposerCommunityOption> {
    val subscribedNames = subscribed.map { it.name.lowercase() }.toSet()
    return (subscribed + cached)
        .distinctBy { community -> community.name.lowercase() }
        .map { community ->
            val known = identity(community.name)
            ComposerCommunityOption(
                name = known.name,
                title = known.description,
                iconImageUri = known.iconImageUri,
                joined = community.name.lowercase() in subscribedNames || community.id in joinedIds,
                favorite = isFavorite(known.name),
            )
        }
}

// ISSUE262_POST_TO_YOUR_PROFILE_V1: Reddit takes a post to a user's profile as
// a post to the profile's own community u_<username> (shown u/<username>); the
// composer policy and the submit already work with that name. Community names
// cannot start with "u_", so the prefix names a profile.
internal fun composerProfileDestination(username: String): String = "u_${username.trim()}"

internal fun isComposerProfileDestination(community: String): Boolean =
    community.trim().removePrefix("/r/").removePrefix("r/").startsWith("u_", ignoreCase = true)

/** "u/<name>" for a profile, "r/<name>" for a community. */
internal fun composerDestinationLabel(community: String): String {
    val name = community.trim().removePrefix("/r/").removePrefix("r/")
    return if (isComposerProfileDestination(name)) "u/${name.drop(2)}" else "r/$name"
}

internal fun composerCommunityPickerOptions(
    known: List<ComposerCommunityOption>,
    remoteMatches: List<ComposerCommunityOption>,
    query: String,
    authenticated: Boolean,
    profileUsername: String? = null,
    // COMPOSERAUDIT01_THE_PROFILE_ROW_IS_IN_THE_APPS_LANGUAGE_V1: the row's shown title, which
    // typing also matches (the English resource by default).
    profileTitle: String = "Your profile",
): List<ComposerCommunityOption> {
    // ISSUE262_POST_TO_YOUR_PROFILE_V1: the signed-in account's profile comes
    // first, as in Reddit's own picker; typed, it matches its name or "profile".
    val profile = profileUsername?.trim()?.takeIf { authenticated && it.isNotEmpty() }?.let { username ->
        ComposerCommunityOption(name = composerProfileDestination(username), title = profileTitle)
    }?.takeIf { option ->
        val typed = query.trim().removePrefix("u/").removePrefix("/u/")
        typed.isBlank() || option.name.drop(2).contains(typed, ignoreCase = true) ||
            profileTitle.contains(query.trim(), ignoreCase = true)
    }
    val localMatches = known
        .filter { option ->
            if (query.isBlank()) {
                !authenticated || option.favorite || option.joined
            } else {
                option.name.contains(query, ignoreCase = true) ||
                    option.title.contains(query, ignoreCase = true)
            }
        }
        .sortedWith(
            compareByDescending<ComposerCommunityOption> { it.favorite }
                .thenByDescending { it.joined }
                .thenBy { it.name.lowercase() },
        )
    return (listOfNotNull(profile) + remoteMatches + localMatches).distinctBy { option -> option.name.lowercase() }
}

@Immutable
data class ComposerCommunitySearchSnapshot(
    val query: String = "",
    val status: ComposerCommunitySearchStatus = ComposerCommunitySearchStatus.IDLE,
    val options: List<ComposerCommunityOption> = emptyList(),
    // COMPOSERAUDIT01_A_COMMUNITY_POLICY_BELONGS_TO_ITS_ACCOUNT_V1
    val accountStableId: String? = null,
)

/** The search when it was made for [activeAccountStableId], else an empty one. */
internal fun ComposerCommunitySearchSnapshot.forAccount(
    activeAccountStableId: String?,
): ComposerCommunitySearchSnapshot =
    if (accountStableId == activeAccountStableId) this else ComposerCommunitySearchSnapshot()

@Immutable
data class PostComposerDraft(
    val id: String = newPostComposerDraftId(),
    val accountStableId: String? = null,
    val community: String = "subshell",
    val type: ComposerPostType = ComposerPostType.TEXT,
    val title: String = "",
    val body: String = "",
    val linkUrl: String = "",
    val inputMode: ComposerInputMode = ComposerInputMode.MARKDOWN,
    val media: List<ComposerMediaAttachment> = emptyList(),
    val flair: ComposerFlair? = null,
    val nsfw: Boolean = false,
    val spoiler: Boolean = false,
    val sendReplies: Boolean = true,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = createdAtEpochMs,
    // CROSSPOST01A1C_SOURCE_CAPSULE_V1
    val crosspostSource: ComposerCrosspostSource? = null,
) {
    val hasContent: Boolean
        get() = crosspostSource != null || title.isNotBlank() ||
            body.isNotBlank() ||
            linkUrl.isNotBlank() ||
            media.isNotEmpty() ||
            flair != null ||
            nsfw || spoiler || !sendReplies

    fun touched(nowEpochMs: Long = System.currentTimeMillis()): PostComposerDraft =
        copy(updatedAtEpochMs = nowEpochMs.coerceAtLeast(createdAtEpochMs))
}

fun newPostComposerDraftId(): String = UUID.randomUUID().toString()

enum class MarkdownAction {
    BOLD,
    ITALIC,
    STRIKETHROUGH,
    QUOTE,
    BULLET_LIST,
    NUMBERED_LIST,
    LINK,
    INLINE_CODE,
    CODE_BLOCK,
    SPOILER,
}

@Immutable
data class MarkdownEdit(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
)

fun applyMarkdownAction(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    action: MarkdownAction,
    placeholders: MarkdownPlaceholders = MarkdownPlaceholders(),
): MarkdownEdit {
    val start = selectionStart.coerceIn(0, text.length)
    val end = selectionEnd.coerceIn(start, text.length)
    val words = placeholders
    return when (action) {
        MarkdownAction.BOLD -> wrapMarkdown(text, start, end, "**", "**", words.bold)
        MarkdownAction.ITALIC -> wrapMarkdown(text, start, end, "_", "_", words.italic)
        MarkdownAction.STRIKETHROUGH -> wrapMarkdown(text, start, end, "~~", "~~", words.struck)
        MarkdownAction.INLINE_CODE -> wrapMarkdown(text, start, end, "`", "`", words.code)
        MarkdownAction.CODE_BLOCK -> prefixMarkdownLines(
            text,
            start,
            end,
            prefix = "    ",
            placeholder = words.code,
        )
        MarkdownAction.QUOTE -> prefixMarkdownLines(text, start, end, prefix = "> ", placeholder = words.quote)
        MarkdownAction.BULLET_LIST -> prefixMarkdownLines(text, start, end, prefix = "- ", placeholder = words.listItem)
        MarkdownAction.NUMBERED_LIST -> prefixNumberedMarkdownLines(text, start, end, words.listItem)
        MarkdownAction.LINK -> linkMarkdown(text, start, end, words.linkText)
        MarkdownAction.SPOILER -> wrapMarkdown(text, start, end, ">!", "!<", words.spoiler)
    }
}

/**
 * COMPOSERAUDIT01_MARKDOWN_PLACEHOLDERS_ARE_IN_THE_APPS_LANGUAGE_V1: the words a formatting
 * button puts in an empty selection. The defaults are the English resources (plain JVM callers);
 * screens pass [markdownPlaceholders].
 */
data class MarkdownPlaceholders(
    val bold: String = "bold text",
    val italic: String = "italic text",
    val struck: String = "struck text",
    val code: String = "code",
    val quote: String = "quote",
    val listItem: String = "list item",
    val linkText: String = "link text",
    val spoiler: String = "spoiler",
)

@Composable
@ReadOnlyComposable
internal fun markdownPlaceholders(): MarkdownPlaceholders = MarkdownPlaceholders(
    bold = stringResource(R.string.composer_md_bold_text),
    italic = stringResource(R.string.composer_md_italic_text),
    struck = stringResource(R.string.composer_md_struck_text),
    code = stringResource(R.string.composer_md_code),
    quote = stringResource(R.string.composer_md_quote),
    listItem = stringResource(R.string.composer_md_list_item),
    linkText = stringResource(R.string.composer_md_link_text),
    spoiler = stringResource(R.string.composer_md_spoiler),
)

fun validatePostComposerDraftIssue(
    draft: PostComposerDraft,
    communityNames: Collection<String>,
    policy: ComposerCommunityPolicy = ComposerCommunityPolicy.local(draft.community),
): ComposerValidationIssue? {
    if (communityNames.none { it.equals(draft.community, ignoreCase = true) }) {
        return ComposerValidationIssue(ComposerValidationField.COMMUNITY, UiText.Resource(R.string.composer_choose_a_community))
    }
    return validatePostComposerContentIssue(draft, policy, remote = false)
}

fun validatePostComposerDraft(
    draft: PostComposerDraft,
    communityNames: Collection<String>,
    policy: ComposerCommunityPolicy = ComposerCommunityPolicy.local(draft.community),
): UiText? = validatePostComposerDraftIssue(draft, communityNames, policy)?.message

fun validateRemoteTextPostComposerDraftIssue(
    draft: PostComposerDraft,
    policy: ComposerCommunityPolicy = ComposerCommunityPolicy.local(draft.community),
): ComposerValidationIssue? {
    val community = draft.community.trim().removePrefix("/r/").removePrefix("r/")
    if (
        community.length !in 1..100 ||
        community.any { !it.isLetterOrDigit() && it != '_' && it != '-' }
    ) {
        return ComposerValidationIssue(ComposerValidationField.COMMUNITY, UiText.Resource(R.string.composer_choose_a_community))
    }
    return validatePostComposerContentIssue(draft, policy, remote = true)
}

fun validateRemoteTextPostComposerDraft(
    draft: PostComposerDraft,
    policy: ComposerCommunityPolicy = ComposerCommunityPolicy.local(draft.community),
): UiText? = validateRemoteTextPostComposerDraftIssue(draft, policy)?.message

private fun validatePostComposerContentIssue(
    draft: PostComposerDraft,
    policy: ComposerCommunityPolicy,
    remote: Boolean,
): ComposerValidationIssue? {
    fun issue(field: ComposerValidationField, message: UiText) =
        ComposerValidationIssue(field = field, message = message)

    // CROSSPOST01A1C_NO_GENERIC_PUBLISH_OR_LOCAL_DOWNGRADE_V1
    // A1D will call the source-bound crosspost gate from its explicit review flow.
    if (draft.type == ComposerPostType.CROSSPOST || draft.crosspostSource != null) {
        return issue(ComposerValidationField.GENERAL, UiText.Resource(R.string.composer_open_this_crosspost_through_its_source_review))
    }
    val title = draft.title.trim()
    if (title.isEmpty()) return issue(ComposerValidationField.TITLE, UiText.Resource(R.string.composer_add_a_title))
    if ('\u0000' in title || '\n' in title || '\r' in title) {
        return issue(ComposerValidationField.TITLE, UiText.Resource(R.string.composer_keep_the_title_on_one_line))
    }
    if (title.length < policy.titleMinLength) {
        return issue(
            ComposerValidationField.TITLE,
            UiText.Resource(R.string.composer_use_at_least_characters_in_the_title, policy.titleMinLength),
        )
    }
    if (title.length > policy.titleMaxLength) {
        return issue(
            ComposerValidationField.TITLE,
            UiText.Resource(R.string.composer_keep_the_title_under_characters, policy.titleMaxLength),
        )
    }
    // COMPOSERAUDIT01_ONE_REQUIRED_WORD_IS_ENOUGH_V1 (code review 2026-11-28): Reddit's
    // "Require words in the title/body" asks for at least one of the listed words, so a
    // community offering "[Question]" or "[Discussion]" accepts either. Reddit checks again
    // at submit and its refusal is shown in its own words (COMPOSERERR01).
    if (missesEveryRequiredString(title, policy.titleRequiredStrings)) {
        return issue(
            ComposerValidationField.TITLE,
            UiText.Resource(R.string.composer_the_title_is_missing_text_required_by),
        )
    }
    if (policy.titleBlockedStrings.any { it.isNotBlank() && title.contains(it, true) }) {
        return issue(
            ComposerValidationField.TITLE,
            UiText.Resource(R.string.composer_the_title_contains_text_blocked_by_this),
        )
    }
    if (!policy.allows(draft.type)) {
        return issue(
            ComposerValidationField.GENERAL,
            // TRANSLATE14_A_REFUSED_POST_TYPE_IS_A_WHOLE_SENTENCE_V1: one sentence per type,
            // not the English type name inside a translated sentence.
            UiText.Resource(
                when (draft.type) {
                    ComposerPostType.TEXT -> R.string.composer_community_does_not_allow_text_posts
                    ComposerPostType.LINK -> R.string.composer_community_does_not_allow_link_posts
                    ComposerPostType.MEDIA -> R.string.composer_community_does_not_allow_media_posts
                    ComposerPostType.CROSSPOST -> R.string.composer_community_does_not_allow_crossposts
                },
            ),
        )
    }
    if (policy.flairRequired && draft.flair == null) {
        return issue(ComposerValidationField.FLAIR, UiText.Resource(R.string.composer_post_flair_is_required))
    }
    val normalizedBody = draft.body.replace("\r\n", "\n").replace('\r', '\n').trim()
    if (!policy.bodyAllowed && normalizedBody.isNotEmpty()) {
        return issue(ComposerValidationField.BODY, COMPOSER_BODY_NOT_ALLOWED_MESSAGE)
    }
    if (policy.bodyRequired && normalizedBody.isEmpty()) {
        return issue(ComposerValidationField.BODY, UiText.Resource(R.string.composer_add_post_body_text))
    }
    if ('\u0000' in draft.body) {
        return issue(
            ComposerValidationField.BODY,
            UiText.Resource(R.string.composer_remove_the_unsupported_character_from_the_post),
        )
    }
    if (normalizedBody.isNotEmpty() && normalizedBody.length < policy.bodyMinLength) {
        return issue(
            ComposerValidationField.BODY,
            UiText.Resource(R.string.composer_use_at_least_characters_in_the_post, policy.bodyMinLength),
        )
    }
    if (normalizedBody.length > policy.bodyMaxLength) {
        return issue(
            ComposerValidationField.BODY,
            UiText.Resource(R.string.composer_keep_the_post_body_under_characters, policy.bodyMaxLength),
        )
    }
    if (missesEveryRequiredString(normalizedBody, policy.bodyRequiredStrings)) {
        return issue(
            ComposerValidationField.BODY,
            UiText.Resource(R.string.composer_the_post_body_is_missing_text_required),
        )
    }
    if (policy.bodyBlockedStrings.any { it.isNotBlank() && normalizedBody.contains(it, true) }) {
        return issue(
            ComposerValidationField.BODY,
            UiText.Resource(R.string.composer_the_post_body_contains_text_blocked_by),
        )
    }

    return when (draft.type) {
        ComposerPostType.CROSSPOST -> issue(
            ComposerValidationField.GENERAL,
            UiText.Resource(R.string.composer_crossposts_require_source_review),
        )
        ComposerPostType.TEXT -> if (draft.media.isNotEmpty()) {
            issue(ComposerValidationField.MEDIA, UiText.Resource(R.string.composer_remove_media_or_switch_the_post_type))
        } else {
            null
        }
        ComposerPostType.LINK -> {
            val uri = draft.linkUrl.trim().asWebUri()
            val host = uri?.webHost()?.lowercase()?.removePrefix("www.")
            when {
                host.isNullOrBlank() -> issue(
                    ComposerValidationField.LINK,
                    UiText.Resource(R.string.composer_add_a_complete_web_link_including_its),
                )
                policy.domainWhitelist.isNotEmpty() &&
                    policy.domainWhitelist.none { host.matchesDomainRule(it) } -> issue(
                    ComposerValidationField.LINK,
                    UiText.Resource(R.string.composer_this_community_doesn_t_allow_links_from),
                )
                policy.domainBlacklist.any { host.matchesDomainRule(it) } -> issue(
                    ComposerValidationField.LINK,
                    UiText.Resource(R.string.composer_this_community_blocks_links_from_that_domain),
                )
                else -> null
            }
        }
        ComposerPostType.MEDIA -> when {
            draft.media.isEmpty() -> issue(ComposerValidationField.MEDIA, UiText.Resource(R.string.composer_add_a_photo_or_video))
            draft.media.size == 1 &&
                !draft.media.single().isComposerVideoSource() &&
                !policy.allowImages -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_this_community_doesn_t_allow_image_posts),
            )
            draft.media.size == 1 &&
                draft.media.single().isComposerVideoGif() &&
                !policy.allowVideoGifs -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_this_community_doesn_t_allow_gif_style),
            )
            draft.media.size == 1 &&
                draft.media.single().isComposerVideoSource() &&
                !draft.media.single().isComposerVideoGif() &&
                !policy.allowVideo -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_this_community_doesn_t_allow_video_posts),
            )
            draft.media.size > COMPOSER_GALLERY_MAX_ITEMS -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_a_gallery_can_contain_up_to_items, COMPOSER_GALLERY_MAX_ITEMS),
            )
            draft.media.size > 1 && !policy.allowGalleries -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_this_community_doesn_t_allow_gallery_posts),
            )
            draft.media.size > 1 && draft.media.any { it.isComposerVideoSource() } ->
                issue(ComposerValidationField.MEDIA, UiText.Resource(R.string.composer_a_gallery_can_contain_photos_and_gifs))
            draft.media.size > 1 && draft.media.any {
                it.kind == ComposerMediaKind.IMAGE && !it.mimeType.isSupportedRedditStaticImageMimeType() ||
                    it.kind == ComposerMediaKind.GIF && !it.mimeType.equals(
                        REDDIT_COMPOSER_GIF_MIME_TYPE,
                        ignoreCase = true,
                    )
            } -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_choose_jpeg_png_webp_or_gif_files),
            )
            draft.media.size > 1 && draft.media.any { it.caption.length > COMPOSER_GALLERY_CAPTION_MAX_LENGTH } ->
                issue(
                    ComposerValidationField.MEDIA,
                    UiText.Resource(R.string.composer_keep_each_gallery_caption_under_characters, COMPOSER_GALLERY_CAPTION_MAX_LENGTH),
                )
            draft.media.size > 1 && draft.media.any { item ->
                item.outboundUrl.isNotBlank() && item.outboundUrl.asWebUri() == null
            } -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_use_a_complete_web_link_for_each),
            )
            remote && draft.media.size == 1 &&
                draft.media.single().isComposerVideoSource() &&
                draft.media.single().mimeType.trim().lowercase() !in setOf(
                    "video/mp4",
                    "video/quicktime",
                    "video/webm",
                ) -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_choose_an_mp4_mov_or_webm_video),
            )
            remote && draft.media.size == 1 &&
                draft.media.single().kind == ComposerMediaKind.GIF &&
                !draft.media.single().isComposerVideoSource() &&
                !draft.media.single().mimeType.equals(
                    REDDIT_COMPOSER_GIF_MIME_TYPE,
                    ignoreCase = true,
                ) -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_choose_a_gif_image),
            )
            remote && draft.media.size == 1 &&
                draft.media.single().kind == ComposerMediaKind.IMAGE &&
                !draft.media.single().mimeType.isSupportedRedditStaticImageMimeType() -> issue(
                ComposerValidationField.MEDIA,
                UiText.Resource(R.string.composer_choose_a_jpeg_png_or_webp_image),
            )
            else -> null
        }
    }
}

fun buildLocalPost(
    draft: PostComposerDraft,
    author: String,
    id: String,
): Post {
    require(draft.type != ComposerPostType.CROSSPOST && draft.crosspostSource == null) {
        "A source-bound crosspost cannot become a local post"
    }
    val linkUri = draft.linkUrl.trim().asWebUri()
    val firstMedia = draft.media.firstOrNull()
    val kind = when (draft.type) {
        ComposerPostType.CROSSPOST -> error("Crossposts require an authenticated create result")
        ComposerPostType.TEXT -> PostKind.TEXT
        ComposerPostType.LINK -> PostKind.LINK
        ComposerPostType.MEDIA -> when {
            draft.media.size > 1 -> PostKind.GALLERY
            firstMedia?.isComposerVideoSource() == true -> PostKind.VIDEO
            firstMedia?.kind == ComposerMediaKind.GIF -> PostKind.GIF
            else -> PostKind.IMAGE
        }
    }
    return Post(
        id = id,
        community = draft.community,
        author = author,
        age = "0m",
        title = draft.title.trim(),
        body = draft.body.trim(),
        score = 1,
        comments = 0,
        kind = kind,
        mediaLabel = when {
            draft.type == ComposerPostType.LINK -> draft.linkUrl.trim()
            draft.media.size > 1 -> "${draft.media.size} items"
            firstMedia != null -> firstMedia.kind.label
            else -> ""
        },
        localMediaUri = firstMedia?.uri?.takeIf { draft.media.size == 1 },
        localMediaMimeType = firstMedia?.mimeType?.takeIf { draft.media.size == 1 },
        gallery = if (draft.media.size > 1) {
            draft.media.mapIndexed { index, media ->
                GalleryItem(
                    id = "$id-media-$index",
                    label = media.caption.ifBlank { media.kind.label },
                    format = when (media.kind) {
                        ComposerMediaKind.IMAGE -> MediaFormat.IMAGE
                        ComposerMediaKind.GIF -> MediaFormat.GIF
                        ComposerMediaKind.VIDEO -> MediaFormat.VIDEO
                    },
                    localMediaUri = media.uri,
                    localMediaMimeType = media.mimeType,
                )
            }
        } else {
            emptyList()
        },
        domain = linkUri?.webHost()?.removePrefix("www."),
        flair = draft.flair?.text,
        spoiler = draft.spoiler,
        nsfw = draft.nsfw,
    )
}

private fun wrapMarkdown(
    text: String,
    start: Int,
    end: Int,
    prefix: String,
    suffix: String,
    placeholder: String,
): MarkdownEdit {
    val selected = text.substring(start, end)
    val content = selected.ifEmpty { placeholder }
    val replacement = prefix + content + suffix
    val updated = text.replaceRange(start, end, replacement)
    val contentStart = start + prefix.length
    val contentEnd = contentStart + content.length
    val cursor = start + replacement.length
    return if (selected.isEmpty()) MarkdownEdit(updated, contentStart, contentEnd)
    else MarkdownEdit(updated, cursor, cursor)
}

private fun prefixMarkdownLines(
    text: String,
    start: Int,
    end: Int,
    prefix: String,
    placeholder: String,
): MarkdownEdit {
    val selected = text.substring(start, end).ifEmpty { placeholder }
    val replacement = selected.lineSequence().joinToString("\n") { line -> "$prefix$line" }
    val updated = text.replaceRange(start, end, replacement)
    val cursor = start + replacement.length
    return if (start == end) MarkdownEdit(updated, start + prefix.length, cursor)
    else MarkdownEdit(updated, cursor, cursor)
}

private fun prefixNumberedMarkdownLines(text: String, start: Int, end: Int, placeholder: String): MarkdownEdit {
    val selected = text.substring(start, end).ifEmpty { placeholder }
    val replacement = selected.lineSequence()
        .mapIndexed { index, line -> "${index + 1}. ${line}" }
        .joinToString("\n")
    val updated = text.replaceRange(start, end, replacement)
    val cursor = start + replacement.length
    return if (start == end) MarkdownEdit(updated, start + 3, cursor)
    else MarkdownEdit(updated, cursor, cursor)
}

private fun linkMarkdown(text: String, start: Int, end: Int, placeholder: String): MarkdownEdit {
    val selected = text.substring(start, end).ifEmpty { placeholder }
    val prefix = "[$selected]("
    val url = "https://"
    val replacement = "$prefix$url)"
    val updated = text.replaceRange(start, end, replacement)
    val urlStart = start + prefix.length
    return MarkdownEdit(updated, urlStart, urlStart + url.length)
}

// LOWUI_WEB_LINKS_ACCEPT_ANY_SCHEME_CASE_AND_UNDERSCORE_HOSTS_V1 (OCB-087):
// "Https://…" (keyboard auto-capitalisation) and hosts with '_' are web links;
// java.net.URI keeps the scheme as typed and has no host for '_'. The link
// itself is not rewritten. A link needs a host ("https:example.com" has none).
private fun String.asWebUri(): URI? = runCatching {
    URI(this).takeIf {
        (it.scheme.equals("http", ignoreCase = true) || it.scheme.equals("https", ignoreCase = true)) &&
            it.webHost() != null
    }
}.getOrNull()

internal fun URI.webHost(): String? = (
    host ?: rawAuthority
        ?.substringAfterLast('@')
        ?.substringBefore(':')
    )?.takeIf { candidate -> candidate.isNotBlank() && '/' !in candidate }


private fun String.isSupportedRedditStaticImageMimeType(): Boolean = when (trim().lowercase()) {
    "image/jpeg",
    "image/jpg",
    "image/png",
    "image/webp",
    "image/*",
    -> true
    else -> false
}

private fun String.matchesDomainRule(rule: String): Boolean {
    val normalized = rule.trim().lowercase().removePrefix("www.").removePrefix("*.")
    return normalized.isNotEmpty() && (this == normalized || endsWith(".$normalized"))
}

/** COMPOSERAUDIT01_ONE_REQUIRED_WORD_IS_ENOUGH_V1: true when words are listed and none is in [text]. */
internal fun missesEveryRequiredString(text: String, required: List<String>): Boolean {
    val listed = required.filter(String::isNotBlank)
    return listed.isNotEmpty() && listed.none { text.contains(it, ignoreCase = true) }
}
