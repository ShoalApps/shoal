package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.Accounts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

class AccountsTest {
    @Test fun cookiesAreMatchedByTheirExactName() {
        assertTrue(Accounts.hasCookie("auth_token=abc", "auth_token"))
        assertTrue(Accounts.hasCookie("lang=en; auth_token=a=b==; ct0=1", "auth_token"))
        assertFalse(Accounts.hasCookie("xauth_token=abc", "auth_token"))
        assertFalse(Accounts.hasCookie("auth_token_old=abc", "auth_token"))
        assertFalse(Accounts.hasCookie("next=auth_token=abc", "auth_token"))
        assertFalse(Accounts.hasCookie(null, "auth_token"))
    }

    @Test fun anEmptyCookieIsNotASession() {
        assertFalse(Accounts.hasCookie("sessionid=; csrftoken=1", "sessionid"))
        assertFalse(Accounts.hasCookie("sessionid=\"\"", "sessionid"))
        assertFalse(Accounts.hasCookie("sessionid", "sessionid"))
    }

    @Test fun savedAccountsKnowWhichServicesAreSignedIn() {
        val saved = Accounts.Saved(cookies = mapOf("x" to "auth_token=abc", "instagram" to "csrftoken=1"))
        assertTrue(saved.signedIn(Accounts.Service.X))
        assertFalse(saved.signedIn(Accounts.Service.INSTAGRAM))
        assertFalse(saved.signedIn(Accounts.Service.YOUTUBE))
    }

    @Test fun signingOutExpiresCookiesForTheHostAndItsParents() {
        assertEquals(
            listOf(
                "__Secure-3PSID=; Max-Age=0; Path=/; Secure",
                "__Secure-3PSID=; Max-Age=0; Path=/; Secure; Domain=.www.youtube.com",
                "__Secure-3PSID=; Max-Age=0; Path=/; Secure; Domain=.youtube.com",
            ),
            Accounts.expiredCookies("www.youtube.com", "__Secure-3PSID=secret"),
        )
        assertEquals(
            listOf("a=; Max-Age=0; Path=/; Secure", "a=; Max-Age=0; Path=/; Secure; Domain=.x.com"),
            Accounts.expiredCookies("x.com", "a=1; a=2"),
        )
        assertEquals(emptyList<String>(), Accounts.expiredCookies("x.com", null))
    }

    @Test fun handlesLoseTheirAtSignAndStrayCharacters() {
        assertEquals("alice.bsky.social", Accounts.bareHandle(" @alice.bsky.social "))
        assertEquals("alice.bsky.social", Accounts.bareHandle("\u202A@alice.bsky.social\u202C"))
        assertEquals("", Accounts.bareHandle(" @ "))
    }

    @Test fun problemsNeverShowRawExceptions() {
        assertEquals("Couldn't connect. Check your connection and try again.", Accounts.problem(UnknownHostException("bsky.social"), "Couldn't sign in"))
        assertEquals("Invalid identifier or password", Accounts.problem(IllegalStateException("Invalid identifier or password"), "Couldn't sign in"))
        assertEquals("Couldn't sign in", Accounts.problem(IllegalStateException(), "Couldn't sign in"))
        assertEquals("Couldn't sign in", Accounts.problem(IllegalArgumentException("Unexpected JSON token at offset 0"), "Couldn't sign in"))
    }
}
