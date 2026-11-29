package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.auth.ComposerPolicyCoordinator
import io.github.brealorg.subshell.auth.UserFlairCoordinator
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedComposerCommunitySearchLoader
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedComposerCommunitySearchResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedComposerPolicyLoader
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedComposerPolicyResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** COMPOSERAUDIT01 (code review of the composer, 2026-11-28): rules the composer reads. */
class ComposerAudit01PolicyTest {
    private val draft = PostComposerDraft(
        community = "subshell",
        type = ComposerPostType.TEXT,
        title = "[Question] How do I sort comments?",
        body = "[Question] body text",
    )
    private val policy = ComposerCommunityPolicy.local("subshell")

    @Test
    fun oneOfTheRequiredTitleWordsIsEnough() {
        val tags = policy.copy(titleRequiredStrings = listOf("[Question]", "[Discussion]"))
        assertNull(validateRemoteTextPostComposerDraftIssue(draft, tags))
        assertNotNull(validateRemoteTextPostComposerDraftIssue(draft.copy(title = "No tag at all"), tags))
    }

    @Test
    fun oneOfTheRequiredBodyWordsIsEnough() {
        val tags = policy.copy(bodyRequiredStrings = listOf("[Question]", "[Discussion]"))
        assertNull(validateRemoteTextPostComposerDraftIssue(draft, tags))
        assertNotNull(validateRemoteTextPostComposerDraftIssue(draft.copy(body = "Nothing required here"), tags))
    }

    @Test
    fun aPolicyAndASearchAreUsedOnlyForTheAccountTheyWereReadFor() {
        val coordinator = ComposerPolicyCoordinator(
            composerPolicyLoader = AuthenticatedComposerPolicyLoader { _, community ->
                AuthenticatedComposerPolicyResult.Loaded(policy.copy(community = community))
            },
            composerCommunitySearchLoader = AuthenticatedComposerCommunitySearchLoader { _, query ->
                AuthenticatedComposerCommunitySearchResult.Loaded(query, listOf(ComposerCommunityOption(name = "pics")))
            },
            userFlairCoordinator = UserFlairCoordinator(manager = null, activeAccountStableId = { null }),
            accountSessionDirectory = { null },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        coordinator.loadComposerPolicy("account-a", "subshell")
        coordinator.searchComposerCommunities("account-a", "pics")

        val snapshot = coordinator.composerPolicy.value
        assertNotNull(snapshot.forAccountAndCommunity("account-a", "subshell"))
        assertNull(snapshot.forAccountAndCommunity("account-b", "subshell"))
        val search = coordinator.composerCommunitySearch.value
        assertSame(search, search.forAccount("account-a"))
        assertTrue(search.forAccount("account-b").options.isEmpty())
    }

    @Test
    fun anAuthorizationThatDidNotStartHandsTheSamePolicyOutAgain() {
        val coordinator = ComposerPolicyCoordinator(
            composerPolicyLoader = AuthenticatedComposerPolicyLoader { _, community ->
                AuthenticatedComposerPolicyResult.Loaded(
                    policy.copy(
                        community = community,
                        postRequirementsStatus = ComposerPostRequirementsStatus.AUTHORIZATION_REQUIRED,
                    ),
                )
            },
            composerCommunitySearchLoader = null,
            userFlairCoordinator = UserFlairCoordinator(manager = null, activeAccountStableId = { null }),
            accountSessionDirectory = { null },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        coordinator.loadComposerPolicy("account-a", "subshell")
        val asked = coordinator.composerPolicy.value

        coordinator.postRequirementsAuthorizationDidNotStart()

        val after = coordinator.composerPolicy.value
        // The composer's Post check waits for revision + 1 and then says access is required.
        assertTrue(after.revision > asked.revision)
        assertEquals(asked.policy, after.policy)
        assertEquals(ComposerSubmitPreflightAction.AUTHORIZE, composerSubmitPreflightAction(after.policy!!))
    }

    @Test
    fun formattingWordsComeFromTheCaller() {
        val nb = MarkdownPlaceholders(bold = "fet tekst", linkText = "lenketekst", listItem = "listepunkt")
        assertEquals("**fet tekst**", applyMarkdownAction("", 0, 0, MarkdownAction.BOLD, nb).text)
        assertEquals("[lenketekst](https://)", applyMarkdownAction("", 0, 0, MarkdownAction.LINK, nb).text)
        assertEquals("1. listepunkt", applyMarkdownAction("", 0, 0, MarkdownAction.NUMBERED_LIST, nb).text)
        assertEquals("**bold text**", applyMarkdownAction("", 0, 0, MarkdownAction.BOLD).text)
    }

    @Test
    fun theProfileRowIsFoundByItsShownTitle() {
        val options = composerCommunityPickerOptions(
            known = emptyList(),
            remoteMatches = emptyList(),
            query = "profil",
            authenticated = true,
            profileUsername = "writer",
            profileTitle = "Profilen din",
        )
        assertEquals(listOf("Profilen din"), options.filter { it.name.startsWith("u_") }.map { it.title })
    }
}
