package space.be1ski.vibits.core.platform.export

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController

actual fun createFileExporter(): FileExporter = IosFileExporter()

private class IosFileExporter : FileExporter {
  override fun export(
    fileName: String,
    content: String,
  ): String? {
    val presenter = topViewController() ?: return null
    val file = NSURL.fileURLWithPath(NSTemporaryDirectory() + fileName)
    val written = content.toUtf8Data().writeToURL(file, atomically = true)
    if (written) presenter.presentShareSheet(file)
    return fileName.takeIf { written }
  }

  private fun topViewController(): UIViewController? {
    val keyWindow =
      UIApplication.sharedApplication.connectedScenes
        .filterIsInstance<UIWindowScene>()
        .filter { it.activationState == UISceneActivationStateForegroundActive }
        .firstNotNullOfOrNull { it.keyWindow }
    return generateSequence(keyWindow?.rootViewController) { it.presentedViewController }.lastOrNull()
  }

  @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
  private fun String.toUtf8Data(): NSData {
    val bytes = encodeToByteArray()
    if (bytes.isEmpty()) return NSData()
    return bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
  }

  @OptIn(ExperimentalForeignApi::class)
  private fun UIViewController.presentShareSheet(file: NSURL) {
    val shareSheet = UIActivityViewController(activityItems = listOf(file), applicationActivities = null)
    // iPad shows the sheet as a popover and crashes when it has no anchor.
    shareSheet.popoverPresentationController?.let { popover ->
      popover.sourceView = view
      popover.sourceRect = view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 0.0, 0.0) }
    }
    // An activity left without finishing keeps the sheet open: it still needs the file.
    shareSheet.completionWithItemsHandler = { activityType, completed, _, _ ->
      if (completed || activityType == null) NSFileManager.defaultManager.removeItemAtURL(file, error = null)
    }
    presentViewController(shareSheet, animated = true, completion = null)
  }
}
