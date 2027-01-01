package space.be1ski.vibits.feature.journal.data.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCocoaErrorDomain
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileNoSuchFileError
import platform.Foundation.NSFileReadNoSuchFileError
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import space.be1ski.vibits.feature.journal.data.DocumentName
import space.be1ski.vibits.feature.journal.data.Documents
import space.be1ski.vibits.feature.journal.data.storedName

private val NONE = listOf(NSFileNoSuchFileError, NSFileReadNoSuchFileError)

actual fun createDocuments(): Documents {
  val folders = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true)
  return FileDocuments(checkNotNull(folders.firstOrNull() as? String) { "There is no folder for the data of the app" })
}

/** The system makes sure itself that a text is written whole or not at all. */
@OptIn(ExperimentalForeignApi::class)
private class FileDocuments(
  private val folder: String,
) : Documents {
  private val DocumentName.path: String get() = "$folder/$storedName.json"

  override suspend fun read(name: DocumentName): String? =
    withContext(Dispatchers.IO) {
      orNone { error -> NSString.stringWithContentsOfFile(name.path, NSUTF8StringEncoding, error) }
    }

  override suspend fun write(
    name: DocumentName,
    text: String,
  ) {
    withContext(Dispatchers.IO) {
      checked { error -> NSFileManager.defaultManager.createDirectoryAtPath(folder, true, null, error) }
      @Suppress("CAST_NEVER_SUCCEEDS")
      checked { error -> (text as NSString).writeToFile(name.path, true, NSUTF8StringEncoding, error) }
    }
  }

  override suspend fun delete(name: DocumentName) {
    withContext(Dispatchers.IO) {
      orNone { error -> NSFileManager.defaultManager.removeItemAtPath(name.path, error).takeIf { it } }
    }
  }

  private fun checked(call: (CPointer<ObjCObjectVar<NSError?>>) -> Boolean) {
    checkNotNull(orNone { error -> call(error).takeIf { it } }) { "The folder is gone" }
  }

  /** Null when the file is not there. Any other failure is thrown. */
  @OptIn(BetaInteropApi::class)
  private fun <T : Any> orNone(call: (CPointer<ObjCObjectVar<NSError?>>) -> T?): T? =
    memScoped {
      val error = alloc<ObjCObjectVar<NSError?>>()
      val result = call(error.ptr)
      val failure = error.value
      check(result != null || (failure?.domain == NSCocoaErrorDomain && failure?.code in NONE)) { "${failure?.domain} ${failure?.code}" }
      result
    }
}
