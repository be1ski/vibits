package space.be1ski.vibits.core.platform.test

import java.util.prefs.AbstractPreferences
import java.util.prefs.BackingStoreException
import java.util.prefs.Preferences
import java.util.prefs.PreferencesFactory

/** Preferences that live in memory, so that a test never works on the real store of the user. */
fun useMemoryPreferences(): MemoryPreferences {
  System.setProperty("java.util.prefs.PreferencesFactory", MemoryPreferencesFactory::class.java.name)
  val root = MemoryPreferencesFactory.root
  check(Preferences.userRoot() === root) {
    "Preferences were used before useMemoryPreferences(): this process works on the real store of the user"
  }
  root.childrenNames().forEach { root.node(it).removeNode() }
  root.clear()
  root.failsToFlush = false
  return root
}

class MemoryPreferencesFactory : PreferencesFactory {
  override fun systemRoot(): Preferences = root

  override fun userRoot(): Preferences = root

  companion object {
    val root = MemoryPreferences(null, "")
  }
}

class MemoryPreferences(
  private val parent: MemoryPreferences?,
  name: String,
) : AbstractPreferences(parent, name) {
  /** Set on the root, it holds for every node. */
  var failsToFlush = false

  /** What the last flush has written: a process that ends leaves no more than this. */
  var onDisk: Map<String, String> = emptyMap()
    private set

  private val values = mutableMapOf<String, String>()
  private val children = mutableMapOf<String, MemoryPreferences>()

  override fun putSpi(
    key: String,
    value: String,
  ) {
    values[key] = value
  }

  override fun getSpi(key: String): String? = values[key]

  override fun removeSpi(key: String) {
    values.remove(key)
  }

  override fun removeNodeSpi() {
    values.clear()
    parent?.children?.remove(name())
  }

  override fun keysSpi(): Array<String> = values.keys.toTypedArray()

  override fun childrenNamesSpi(): Array<String> = children.keys.toTypedArray()

  override fun childSpi(name: String): AbstractPreferences = children.getOrPut(name) { MemoryPreferences(this, name) }

  override fun syncSpi() = failIfAsked()

  override fun flushSpi() {
    failIfAsked()
    onDisk = values.toMap()
  }

  private fun failIfAsked() {
    if (MemoryPreferencesFactory.root.failsToFlush) throw BackingStoreException("disk full")
  }
}
