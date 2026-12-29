package io.github.hooh24.tobira.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlSecretsTest {

    @Test
    fun removesUserAndPassword() {
        assertEquals("https://a.test/x", UrlSecrets.strip("https://me:pw@a.test/x"))
        assertEquals("https://a.test/x", UrlSecrets.strip("https://me@a.test/x"))
        assertEquals("https://a.test/x", UrlSecrets.strip("https://me:p@w@a.test/x"))
    }

    @Test
    fun removesSecretParameters() {
        val names = listOf(
            "token", "access_token", "accessToken", "csrf-token", "api_key", "apiKey", "API-KEY", "key", "password",
            "client_secret", "sig", "X-Amz-Signature", "X-Amz-Credential", "sessionid", "PHPSESSID", "auth", "user[password]",
            "user%5Bpassword%5D",
        )
        for (name in names) {
            assertEquals(name, "https://a.test/x?a=1&b=2", UrlSecrets.strip("https://a.test/x?a=1&$name=S3CRET&b=2"))
            assertEquals(name, "https://a.test/x", UrlSecrets.strip("https://a.test/x?$name=S3CRET"))
        }
        assertEquals("https://a.test/x?a=1", UrlSecrets.strip("https://a.test/x?a=1&token=x&key=y"))
        assertEquals("https://a.test/x#top", UrlSecrets.strip("https://a.test/x?token=x#top"))
        assertEquals("https://a.test/x", UrlSecrets.strip("https://a.test/x#access_token=abc&id_token=def"))
        assertEquals("https://a.test/#/login", UrlSecrets.strip("https://a.test/#/login?token=abc"))
        assertEquals("https://a.test/x?a=1", UrlSecrets.strip("https://a.test/x;jsessionid=ABC?a=1"))
    }

    @Test
    fun keepsEverythingElse() {
        val urls = listOf(
            "https://a.test/@user/post",
            "https://a.test/?q=user@mail.test",
            "https://a.test/?monkey=1&author=2&keyword=3&page=4&code=7203",
            "https://a.test/?q=token=1&&x=?",
            "https://a.test/search?key=%s",
            "https://a.test/token/key#section",
            "メモ: token=1",
        )
        for (url in urls) assertEquals(url, UrlSecrets.strip(url))
    }
}
