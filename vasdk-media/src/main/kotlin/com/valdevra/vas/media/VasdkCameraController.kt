package com.valdevra.vas.media

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.TotalCaptureResult
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk
import java.util.concurrent.atomic.AtomicReference

enum class VasdkLensFacing { FRONT, BACK, EXTERNAL, UNKNOWN }

data class VasdkCameraInfo(
  val id: String,
  val facing: VasdkLensFacing,
  val sensorOrientationDeg: Int,
  val hasFlash: Boolean,
)

/**
 * Native Camera2 capability inspector, preview session controller, and still-frame JPEG capture engine.
 */
class VasdkCameraController(private val context: Context) : VasdkDisposable {

  private val cameraManager: CameraManager? =
    context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

  private var cameraThread: HandlerThread? = null
  private var cameraHandler: Handler? = null
  private var activeDevice: CameraDevice? = null
  private var activeSession: CameraCaptureSession? = null
  private var stillImageReader: ImageReader? = null
  private val pendingCaptureCallback = AtomicReference<((VasdkResult<ByteArray>) -> Unit)?>(null)

  fun inspectCameras(): VasdkResult<List<VasdkCameraInfo>> = runCatchingVasdk(
    errorMapper = { VasdkError.Platform("Camera inspection failed: ${it.message}", cause = it) },
  ) {
    val manager = cameraManager ?: return@runCatchingVasdk emptyList()
    manager.cameraIdList.map { id ->
      val chars = manager.getCameraCharacteristics(id)
      val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
        CameraCharacteristics.LENS_FACING_FRONT -> VasdkLensFacing.FRONT
        CameraCharacteristics.LENS_FACING_BACK -> VasdkLensFacing.BACK
        CameraCharacteristics.LENS_FACING_EXTERNAL -> VasdkLensFacing.EXTERNAL
        else -> VasdkLensFacing.UNKNOWN
      }
      val orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
      val flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false
      VasdkCameraInfo(id = id, facing = facing, sensorOrientationDeg = orientation, hasFlash = flash)
    }
  }

  @SuppressLint("MissingPermission")
  fun openPreview(
    cameraId: String,
    previewSurface: Surface,
    captureWidth: Int = 1280,
    captureHeight: Int = 720,
    onReady: (VasdkResult<Unit>) -> Unit,
  ): VasdkResult<Unit> {
    if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
      return VasdkResult.Failure(
        VasdkError.Platform(
          message = "CAMERA permission not granted",
          missingPermission = Manifest.permission.CAMERA,
        ),
      )
    }
    val manager = cameraManager
      ?: return VasdkResult.Failure(VasdkError.Platform("CameraManager unavailable"))

    ensureHandler()
    pendingCaptureCallback.getAndSet(null)?.invoke(
      VasdkResult.Failure(VasdkError.Cancelled("Camera session reopened")),
    )
    runCatching { activeSession?.close() }
    activeSession = null
    runCatching { activeDevice?.close() }
    activeDevice = null
    stillImageReader?.close()
    val reader = ImageReader.newInstance(captureWidth, captureHeight, ImageFormat.JPEG, 2)
    reader.setOnImageAvailableListener({ r ->
      val callback = pendingCaptureCallback.getAndSet(null)
      val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
      try {
        val buffer = image.planes.firstOrNull()?.buffer
        val bytes = if (buffer != null) {
          ByteArray(buffer.remaining()).also { buffer.get(it) }
        } else {
          ByteArray(0)
        }
        callback?.invoke(VasdkResult.Success(bytes))
      } catch (t: Throwable) {
        callback?.invoke(VasdkResult.Failure(VasdkError.Platform("Image read failed: ${t.message}", cause = t)))
      } finally {
        image.close()
      }
    }, cameraHandler)
    stillImageReader = reader

    return runCatchingVasdk(errorMapper = { VasdkError.Platform("Unable to open camera $cameraId: ${it.message}", cause = it) }) {
      manager.openCamera(
        cameraId,
        object : CameraDevice.StateCallback() {
          override fun onOpened(camera: CameraDevice) {
            activeDevice = camera
            runCatching {
              @Suppress("DEPRECATION")
              camera.createCaptureSession(
                listOf(previewSurface, reader.surface),
                object : CameraCaptureSession.StateCallback() {
                  override fun onConfigured(session: CameraCaptureSession) {
                    activeSession = session
                    val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                      addTarget(previewSurface)
                    }
                    session.setRepeatingRequest(req.build(), null, cameraHandler)
                    onReady(VasdkResult.Success(Unit))
                  }

                  override fun onConfigureFailed(session: CameraCaptureSession) {
                    onReady(VasdkResult.Failure(VasdkError.Platform("Camera capture session configure failed")))
                  }
                },
                cameraHandler,
              )
            }.onFailure { err ->
              onReady(VasdkResult.Failure(VasdkError.Platform(err.message ?: "Session creation error", cause = err)))
            }
          }

          override fun onDisconnected(camera: CameraDevice) {
            camera.close()
            if (activeDevice == camera) {
              activeDevice = null
              activeSession = null
            }
            pendingCaptureCallback.getAndSet(null)?.invoke(
              VasdkResult.Failure(VasdkError.Platform("Camera disconnected")),
            )
          }

          override fun onError(camera: CameraDevice, error: Int) {
            camera.close()
            if (activeDevice == camera) {
              activeDevice = null
              activeSession = null
            }
            pendingCaptureCallback.getAndSet(null)?.invoke(
              VasdkResult.Failure(VasdkError.Platform("CameraDevice error code=$error")),
            )
            onReady(VasdkResult.Failure(VasdkError.Platform("CameraDevice error code=$error")))
          }
        },
        cameraHandler,
      )
    }
  }

  fun captureStillJpeg(onCaptured: (VasdkResult<ByteArray>) -> Unit): VasdkResult<Unit> {
    val camera = activeDevice
      ?: return VasdkResult.Failure(VasdkError.State("Camera device is not open"))
    val session = activeSession
      ?: return VasdkResult.Failure(VasdkError.State("Camera preview session is not active"))
    val reader = stillImageReader
      ?: return VasdkResult.Failure(VasdkError.State("Still capture ImageReader is not initialized"))

    if (!pendingCaptureCallback.compareAndSet(null, onCaptured)) {
      return VasdkResult.Failure(VasdkError.State("A still capture is already in progress"))
    }
    return runCatchingVasdk(errorMapper = { VasdkError.Platform("Still capture trigger failed: ${it.message}", cause = it) }) {
      val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
        addTarget(reader.surface)
      }
      session.capture(
        req.build(),
        object : CameraCaptureSession.CaptureCallback() {
          override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: android.hardware.camera2.CaptureRequest,
            result: TotalCaptureResult,
          ) {
            // Delivered via ImageReader.OnImageAvailableListener
          }
        },
        cameraHandler,
      )
      Unit
    }.onFailure {
      pendingCaptureCallback.set(null)
    }
  }

  private fun ensureHandler() {
    if (cameraThread == null) {
      cameraThread = HandlerThread("vasdk-camera2").apply {
        start()
        cameraHandler = Handler(looper)
      }
    }
  }

  override fun dispose() {
    pendingCaptureCallback.set(null)
    runCatching { activeSession?.close() }
    activeSession = null
    runCatching { activeDevice?.close() }
    activeDevice = null
    runCatching { stillImageReader?.close() }
    stillImageReader = null
    runCatching { cameraThread?.quitSafely() }
    cameraThread = null
    cameraHandler = null
  }
}
