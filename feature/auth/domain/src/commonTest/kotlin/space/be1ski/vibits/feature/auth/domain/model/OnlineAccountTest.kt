package space.be1ski.vibits.feature.auth.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class OnlineAccountTest {
  private val alice = ServerUser("users/alice", Instant.parse("2026-01-02T03:04:05Z"))
  private val stored = OnlineAccount("https://a.example", alice)
  private val storedCredentials = Credentials("https://a.example", "token")
  private val newToken = Credentials("https://a.example", "new token")

  @Test
  fun `when the user has a new token at the same address then it is the same account`() {
    assertTrue(isSameAccount(stored, storedCredentials, newToken, alice))
  }

  @Test
  fun `when the address differs only by spaces and a trailing slash then it is the same account`() {
    assertTrue(isSameAccount(stored, storedCredentials, Credentials("https://a.example/ ", "new token"), alice))
  }

  @Test
  fun `when the same name is at another address then it is another account`() {
    assertFalse(isSameAccount(stored, storedCredentials, Credentials("https://b.example", "token"), alice))
  }

  @Test
  fun `when the name differs then it is another account`() {
    assertFalse(isSameAccount(stored, storedCredentials, newToken, alice.copy(name = "users/bob")))
  }

  @Test
  fun `when another user has the same pair then it is another account`() {
    assertFalse(isSameAccount(stored, storedCredentials, storedCredentials, alice.copy(name = "users/bob")))
  }

  @Test
  fun `when the same name was created at another time then it is another account`() {
    val recreated = alice.copy(createTime = Instant.parse("2026-05-06T07:08:09Z"))

    assertFalse(isSameAccount(stored, storedCredentials, newToken, recreated))
  }

  @Test
  fun `when the creation time is missing on one side then the name decides`() {
    val withoutTime = alice.copy(createTime = null)

    assertTrue(isSameAccount(stored, storedCredentials, newToken, withoutTime))
    assertTrue(isSameAccount(stored.copy(user = withoutTime), storedCredentials, newToken, alice))
  }

  @Test
  fun `when the creation times are one moment in two formats then it is the same account`() {
    val sameMoment = alice.copy(createTime = Instant.parse("2026-01-02T06:04:05+03:00"))

    assertTrue(isSameAccount(stored, storedCredentials, newToken, sameMoment))
  }

  @Test
  fun `when the new user is unknown then the pair decides`() {
    assertTrue(isSameAccount(stored, storedCredentials, Credentials(" https://a.example/", " token "), user = null))
    assertFalse(isSameAccount(stored, storedCredentials, newToken, user = null))
    assertFalse(isSameAccount(stored, storedCredentials, Credentials("https://b.example", "token"), user = null))
  }

  @Test
  fun `when no account is stored then the pair decides`() {
    assertTrue(isSameAccount(stored = null, storedCredentials, storedCredentials, alice))
    assertFalse(isSameAccount(stored = null, storedCredentials, newToken, alice))
    assertFalse(isSameAccount(stored = null, Credentials("", ""), storedCredentials, alice))
  }
}
