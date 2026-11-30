package io.github.brealorg.subshell.model

/** ISSUE319_A_RANDOM_COMMUNITY_IS_REALLY_RANDOM_V1: which button was tapped. */
enum class RandomCommunityKind { SFW, NSFW }

/** What a tap on "Random" or "Random NSFW" found. */
sealed interface RandomCommunityPick {
    data class Found(val name: String) : RandomCommunityPick

    /**
     * #263: Reddit answered and offered nothing of this kind that may be
     * drawn. For NSFW this is seen for a reader whose Reddit account hides
     * NSFW communities, so trying again does not help. [communitiesRead] is
     * for the diagnostics log.
     */
    data class NoneOffered(val communitiesRead: Int) : RandomCommunityPick

    /**
     * ISSUE293_LANGUAGE_FILTER_V1: Reddit offered communities, but every one is
     * known to be in a language the reader left out.
     */
    data object NoneInShownLanguages : RandomCommunityPick

    /** Reddit could not be asked (a read failed, a rate limit, or no loader). */
    data object Failed : RandomCommunityPick
}

/** ISSUE319: the community Random opened, the kind it drew and for which account. */
data class RandomCommunityVisit(
    val communityName: String,
    val kind: RandomCommunityKind,
    val accountId: String?,
)
