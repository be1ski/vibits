package space.be1ski.vibits.web

import kotlinx.browser.localStorage

private const val LIVE_TAB_KEY = "vibits.live_tab"

/** The ID of the page that works, or of the one that wants to. */
internal fun readLiveTabId(): String? = localStorage.getItem(LIVE_TAB_KEY)

/** Returns false if the storage is full. Every ID has the same length, so a full one can still replace another ID. */
internal fun writeLiveTabId(id: String): Boolean = runCatching { localStorage.setItem(LIVE_TAB_KEY, id) }.isSuccess
