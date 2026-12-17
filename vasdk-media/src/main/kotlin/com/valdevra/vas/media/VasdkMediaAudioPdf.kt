package com.valdevra.vas.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.ParcelFileDescriptor
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.concurrency.VasdkObservable
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk
import java.io.File

enum class VasdkAudioState { IDLE, PREPARED, PLAYING, PAUSED, COMPLETED, ERROR, RELEASED }

/**
 * Lightweight state-machine wrapper over Android MediaPlayer with observable state.
 */
class VasdkAudioPlayer : VasdkDisposable {
  private var player: MediaPlayer? = MediaPlayer()
  private val stateInternal = VasdkMutableState(VasdkAudioState.IDLE)
  val state: VasdkObservable<VasdkAudioState> = stateInternal

  fun prepareFile(path: String): VasdkResult<Unit> = runCatchingVasdk(
    errorMapper = { VasdkError.Io("Audio prepare failed: ${it.message}", cause = it) },
  ) {
    val mp = player ?: throw IllegalStateException("Player already released")
    mp.reset()
    mp.setDataSource(path)
    mp.setOnCompletionListener { stateInternal.set(VasdkAudioState.COMPLETED) }
    mp.setOnErrorListener { _, _, _ ->
      stateInternal.set(VasdkAudioState.ERROR)
      true
    }
    mp.prepare()
    stateInternal.set(VasdkAudioState.PREPARED)
  }

  fun play(): VasdkResult<Unit> = runCatchingVasdk(
    errorMapper = { VasdkError.State("Cannot play in state ${stateInternal.value}: ${it.message}", cause = it) },
  ) {
    val mp = player ?: throw IllegalStateException("Player released")
    mp.start()
    stateInternal.set(VasdkAudioState.PLAYING)
  }

  fun pause(): VasdkResult<Unit> = runCatchingVasdk(
    errorMapper = { VasdkError.State("Cannot pause: ${it.message}", cause = it) },
  ) {
    val mp = player ?: throw IllegalStateException("Player released")
    if (mp.isPlaying) {
      mp.pause()
      stateInternal.set(VasdkAudioState.PAUSED)
    }
  }

  fun durationMs(): Int = runCatching { player?.duration ?: 0 }.getOrDefault(0)
  fun currentPositionMs(): Int = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)

  override fun dispose() {
    runCatching { player?.release() }
    player = null
    stateInternal.set(VasdkAudioState.RELEASED)
  }
}

/**
 * Permission-guarded native MediaRecorder wrapper for AAC/MPEG-4 voice/audio capture.
 */
class VasdkAudioRecorder(private val context: Context) : VasdkDisposable {
  private var recorder: MediaRecorder? = null
  var isRecording: Boolean = false
    private set

  fun startRecording(outputFile: File): VasdkResult<File> {
    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      return VasdkResult.Failure(
        VasdkError.Platform(
          message = "RECORD_AUDIO permission not granted",
          missingPermission = Manifest.permission.RECORD_AUDIO,
        ),
      )
    }
    return runCatchingVasdk(errorMapper = { VasdkError.Io("Audio record start failed: ${it.message}", cause = it) }) {
      outputFile.parentFile?.mkdirs()
      val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
      } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
      }
      rec.setAudioSource(MediaRecorder.AudioSource.MIC)
      rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
      rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
      rec.setOutputFile(outputFile.absolutePath)
      rec.prepare()
      rec.start()
      recorder = rec
      isRecording = true
      outputFile
    }
  }

  fun stopRecording(): VasdkResult<Unit> = runCatchingVasdk(
    errorMapper = { VasdkError.Io("Audio record stop failed: ${it.message}", cause = it) },
  ) {
    recorder?.apply {
      stop()
      reset()
      release()
    }
    recorder = null
    isRecording = false
  }

  override fun dispose() {
    runCatching { recorder?.release() }
    recorder = null
    isRecording = false
  }
}

/**
 * Native PdfRenderer wrapper for safe PDF page inspection and ARGB_8888 rendering.
 */
class VasdkPdfDocument private constructor(
  private val pfd: ParcelFileDescriptor,
  private val renderer: PdfRenderer,
) : VasdkDisposable {

  val pageCount: Int get() = renderer.pageCount

  fun renderPage(pageIndex: Int, targetWidthPx: Int = 1080): VasdkResult<Bitmap> {
    if (pageIndex < 0 || pageIndex >= pageCount) {
      return VasdkResult.Failure(VasdkError.Validation("Page index $pageIndex out of bounds [0, $pageCount)"))
    }
    return runCatchingVasdk(errorMapper = { VasdkError.Io("PDF render failed: ${it.message}", cause = it) }) {
      renderer.openPage(pageIndex).use { page ->
        val width = targetWidthPx.coerceAtLeast(1)
        val height = ((width.toFloat() / page.width.coerceAtLeast(1)) * page.height).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
      }
    }
  }

  override fun dispose() {
    runCatching { renderer.close() }
    runCatching { pfd.close() }
  }

  companion object {
    fun open(file: File): VasdkResult<VasdkPdfDocument> {
      if (!file.exists()) {
        return VasdkResult.Failure(VasdkError.Io("PDF file not found: ${file.absolutePath}", code = "VASDK_NOT_FOUND"))
      }
      return runCatchingVasdk(errorMapper = { VasdkError.Io("Failed to open PDF: ${it.message}", cause = it) }) {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        VasdkPdfDocument(pfd, renderer)
      }
    }
  }
}
