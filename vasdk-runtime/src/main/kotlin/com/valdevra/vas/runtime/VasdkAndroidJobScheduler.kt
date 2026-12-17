package com.valdevra.vas.runtime

import android.Manifest
import android.annotation.SuppressLint
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.PersistableBundle
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult

data class VasdkAndroidJobSpec(
  val jobId: Int,
  val serviceClass: Class<out JobService>,
  val requiresNetwork: Boolean = false,
  val requiresUnmeteredNetwork: Boolean = false,
  val requiresCharging: Boolean = false,
  val requiresDeviceIdle: Boolean = false,
  val persisted: Boolean = false,
  val minimumLatencyMs: Long = 0L,
  val periodicIntervalMs: Long = 0L,
  val backoffDelayMs: Long = 30_000L,
  val extras: PersistableBundle? = null,
)

/**
 * Native OS-backed background job scheduling bridge over Android JobScheduler (zero WorkManager dep).
 */
class VasdkAndroidJobScheduler(
  context: Context,
) {
  private val appContext = context.applicationContext ?: context
  private val scheduler: JobScheduler? =
    appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler

  fun schedule(spec: VasdkAndroidJobSpec): VasdkResult<Int> {
    val js = scheduler
      ?: return VasdkResult.Failure(VasdkError.Platform("JobScheduler system service unavailable"))
    if (spec.periodicIntervalMs > 0L && spec.minimumLatencyMs > 0L) {
      return VasdkResult.Failure(
        VasdkError.Validation("JobInfo cannot set both periodicIntervalMs and minimumLatencyMs"),
      )
    }

    val builder = JobInfo.Builder(spec.jobId, ComponentName(appContext, spec.serviceClass))
    val networkType = when {
      spec.requiresUnmeteredNetwork -> JobInfo.NETWORK_TYPE_UNMETERED
      spec.requiresNetwork -> JobInfo.NETWORK_TYPE_ANY
      else -> JobInfo.NETWORK_TYPE_NONE
    }
    builder.setRequiredNetworkType(networkType)
    builder.setRequiresCharging(spec.requiresCharging)
    builder.setRequiresDeviceIdle(spec.requiresDeviceIdle)
    if (spec.persisted) {
      if (appContext.checkSelfPermission(Manifest.permission.RECEIVE_BOOT_COMPLETED) != PackageManager.PERMISSION_GRANTED) {
        return VasdkResult.Failure(
          VasdkError.Platform(
            message = "RECEIVE_BOOT_COMPLETED permission required for persisted jobs",
            missingPermission = Manifest.permission.RECEIVE_BOOT_COMPLETED,
          ),
        )
      }
      applyPersisted(builder)
    }

    if (spec.periodicIntervalMs > 0L) {
      builder.setPeriodic(spec.periodicIntervalMs.coerceAtLeast(15L * 60_000L))
    } else {
      if (spec.minimumLatencyMs > 0L) {
        builder.setMinimumLatency(spec.minimumLatencyMs)
      }
      builder.setBackoffCriteria(spec.backoffDelayMs.coerceAtLeast(10_000L), JobInfo.BACKOFF_POLICY_EXPONENTIAL)
    }
    if (spec.extras != null) {
      builder.setExtras(spec.extras)
    }

    val outcome = js.schedule(builder.build())
    return if (outcome == JobScheduler.RESULT_SUCCESS) {
      VasdkResult.Success(spec.jobId)
    } else {
      VasdkResult.Failure(VasdkError.Platform("JobScheduler rejected jobId=${spec.jobId}"))
    }
  }

  @SuppressLint("MissingPermission")
  private fun applyPersisted(builder: JobInfo.Builder) {
    builder.setPersisted(true)
  }

  fun cancel(jobId: Int) {
    scheduler?.cancel(jobId)
  }

  fun cancelAll() {
    scheduler?.cancelAll()
  }

  fun pendingJobIds(): List<Int> =
    scheduler?.allPendingJobs?.map { it.id }?.sorted().orEmpty()
}
