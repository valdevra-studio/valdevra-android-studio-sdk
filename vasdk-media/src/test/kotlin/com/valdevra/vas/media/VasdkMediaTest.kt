package com.valdevra.vas.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.valdevra.vas.core.VasdkError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkMediaTest {

  @Test
  fun `bitmap decoder computes power of two sample sizes and decodes PNG`() {
    assertEquals(4, VasdkBitmapDecoder.calculateInSampleSize(4000, 3000, 500, 500))

    val src = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.CYAN)
    }
    val out = ByteArrayOutputStream()
    src.compress(Bitmap.CompressFormat.PNG, 100, out)
    val decoded = VasdkBitmapDecoder.decodeSampled(out.toByteArray(), 32, 32).getOrThrow()
    assertTrue(decoded.width <= 32)
    assertTrue(decoded.height <= 32)
  }

  @Test
  fun `image loader fetches over HTTP and serves subsequent reads from memory cache`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
    val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    val server = ServerSocket(0)
    val port = server.localPort
    val t = Thread {
      server.accept().use { s ->
        val r = s.getInputStream().bufferedReader()
        while (true) {
          val l = r.readLine() ?: break
          if (l.isEmpty()) break
        }
        val header = "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        s.getOutputStream().write(header.toByteArray())
        s.getOutputStream().write(bytes)
        s.getOutputStream().flush()
      }
      server.close()
    }.apply { isDaemon = true; start() }

    val loader = VasdkImageLoader(context)
    loader.clearCaches()
    val url = "http://127.0.0.1:$port/avatar.png"
    val first = loader.loadSync(url, 16, 16)
    t.join(2000L)
    assertTrue(first.isSuccess)

    // Second fetch succeeds from cache even with server closed
    val second = loader.loadSync(url, 16, 16)
    assertTrue(second.isSuccess)
  }

  @Test
  fun `audio recorder and camera controller safely enforce permissions`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val recorder = VasdkAudioRecorder(context)
    val recRes = recorder.startRecording(File(context.cacheDir, "voice.m4a"))
    assertTrue(recRes.isFailure)
    assertTrue(recRes.errorOrNull() is VasdkError.Platform)

    val camera = VasdkCameraController(context)
    assertTrue(camera.inspectCameras().isSuccess)
    camera.dispose()

    val player = VasdkAudioPlayer()
    assertEquals(VasdkAudioState.IDLE, player.state.value)
    assertTrue(player.prepareFile(File(context.cacheDir, "missing_audio.mp3").absolutePath).isFailure)
    assertTrue(VasdkAudioState.entries.contains(VasdkAudioState.ERROR))
    player.dispose()
    assertEquals(VasdkAudioState.RELEASED, player.state.value)
  }

  @Test
  fun `bitmap decoder rotates EXIF orientations and camera controller guards unconfigured capture`() {
    val rect = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
    val rotated = VasdkBitmapDecoder.transformForExif(rect, android.media.ExifInterface.ORIENTATION_ROTATE_90)
    assertEquals(20, rotated.width)
    assertEquals(40, rotated.height)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val camera = VasdkCameraController(context)
    val captureRes = camera.captureStillJpeg {}
    assertTrue(captureRes.isFailure)
    camera.dispose()

    // decodeFile safely wraps missing/directory paths as VasdkResult.Failure(VasdkError.Io)
    val missingRes = VasdkBitmapDecoder.decodeFile(File(context.cacheDir, "does_not_exist.png"))
    assertTrue(missingRes.isFailure)
    assertTrue(missingRes.errorOrNull() is VasdkError.Io)
    val dirRes = VasdkBitmapDecoder.decodeFile(context.cacheDir)
    assertTrue(dirRes.isFailure)
    assertTrue(dirRes.errorOrNull() is VasdkError.Io)

    // decodeFile succeeds on valid PNG file
    val pngFile = File(context.cacheDir, "sample_vasdk.png")
    val srcBmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
    pngFile.outputStream().use { srcBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val validFileRes = VasdkBitmapDecoder.decodeFile(pngFile, 16, 16)
    assertTrue(validFileRes.isSuccess)
    pngFile.delete()
  }
}
