package space.be1ski.vibits.web

import kotlinx.browser.localStorage
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val LIVE_TAB_KEY = "vibits.live_tab"

/** Another one after each press of "Use here", in whichever tab. Null until the first press. */
internal fun readLiveTabId(): String? = localStorage.getItem(LIVE_TAB_KEY)

/** Returns null if the storage is full. Every ID has the same length, so a full one can still replace another ID. */
@OptIn(ExperimentalUuidApi::class)
internal fun writeNewLiveTabId(): String? =
  Uuid.random().toString().takeIf { id -> runCatching { localStorage.setItem(LIVE_TAB_KEY, id) }.isSuccess }
