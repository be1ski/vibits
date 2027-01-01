package space.be1ski.vibits.core.platform.storage

/**
 * Deletes what versions up to 1.9.0 stored under their own names, except for their offline data. It never throws: what
 * could not be deleted is tried again at the next call.
 */
expect fun deleteOldStores()
