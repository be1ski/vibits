package space.be1ski.vibits.core.platform.storage

import kotlinx.browser.localStorage

actual fun deleteOldStores() =
  deleteOld("localStorage") {
    deleteOldWebKeys(
      // The list is complete before the first key goes: every removal moves the ones behind it
      keys = (0 until localStorage.length).mapNotNull { localStorage.key(it) },
      remove = localStorage::removeItem,
    )
  }
