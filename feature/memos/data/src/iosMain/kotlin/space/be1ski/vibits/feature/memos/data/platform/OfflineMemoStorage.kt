package space.be1ski.vibits.feature.memos.data.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import platform.Foundation.NSCocoaErrorDomain
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSError
import platform.Foundation.NSFileReadNoSuchFileError
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUnderlyingErrorKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import space.be1ski.vibits.feature.memos.data.internal.decodeOfflineMemos
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto

actual fun createOfflineMemoStorage(): OfflineMemoStorage = IosOfflineMemoStorage()

private class IosOfflineMemoStorage : OfflineMemoStorage {
  private val fileName = "memos.json"

  @OptIn(ExperimentalSerializationApi::class)
  private val json =
    Json {
      ignoreUnknownKeys = true
      prettyPrint = true
      exceptionsWithDebugInfo = false
    }

  @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
  override fun load(): OfflineMemosFileDto =
    memScoped {
      val path = requireFilePath()
      val readError = alloc<ObjCObjectVar<NSError?>>()
      val content = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, readError.ptr)
      if (content != null) return json.decodeOfflineMemos(content)
      val nsError = readError.value
      if (nsError?.domain == NSCocoaErrorDomain && nsError?.code == NSFileReadNoSuchFileError) return OfflineMemosFileDto()
      error("Cannot read offline memos from $path: ${nsError.describe()}")
    }

  @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
  override fun save(data: OfflineMemosFileDto) {
    val path = requireFilePath()
    val content = json.encodeToString(OfflineMemosFileDto.serializer(), data)
    val bytes = content.encodeToByteArray()
    val nsData =
      bytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
      }
    memScoped {
      val writeError = alloc<ObjCObjectVar<NSError?>>()
      check(nsData.writeToFile(path, NSDataWritingAtomic, writeError.ptr)) {
        "Cannot write offline memos to $path: ${writeError.value.describe()}"
      }
    }
  }

  @OptIn(ExperimentalForeignApi::class)
  private fun requireFilePath(): String {
    val paths = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    val documentsDir = checkNotNull(paths.firstOrNull() as? String) { "Documents directory is unavailable" }
    return "$documentsDir/$fileName"
  }

  private fun NSError?.describe(): String {
    if (this == null) return "unknown error"
    val underlying = (userInfo[NSUnderlyingErrorKey] as? NSError)?.let { " (underlying ${it.domain} error ${it.code})" }
    return "$domain error $code${underlying.orEmpty()}"
  }
}
