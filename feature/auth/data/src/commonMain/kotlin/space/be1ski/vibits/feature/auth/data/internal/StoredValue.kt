package space.be1ski.vibits.feature.auth.data.internal

/** One value of a platform store. */
internal interface StoredValue {
  fun read(): String?

  /**
   * Returns once the value is on the disk, and throws if it does not get there. Memory can hold the new value even
   * then. Null removes the value.
   */
  fun write(value: String?)
}
