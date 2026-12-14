package io.github.mgs1994.nodevigil.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.mgs1994.nodevigil.data.repository.ConnectionMode
import io.github.mgs1994.nodevigil.data.repository.HttpServerRepository
import io.github.mgs1994.nodevigil.data.repository.HttpTlsKeyStore
import io.github.mgs1994.nodevigil.data.repository.SharedPrefsServerConfigStore
import kotlinx.coroutines.delay

class JobWatcherWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID)?.takeIf { it.isNotBlank() } ?: return Result.failure()
        val cfg = SharedPrefsServerConfigStore(applicationContext).load()
        if (cfg.useDemoMode || cfg.connectionMode != ConnectionMode.AGENT || cfg.normalizedBaseUrl.isBlank()) {
            return Result.success()
        }

        val repo = HttpServerRepository(
            baseUrl = cfg.normalizedBaseUrl,
            authToken = cfg.authToken,
            fallbackBaseUrl = cfg.normalizedFallbackUrl,
            tlsKeyStore = HttpTlsKeyStore(applicationContext)
        )
        val notifier = AndroidServerAlertNotifier(applicationContext)

        var consecutiveErrors = 0
        // Poll up to 30 minutes (600 * 3s) for long multi-GB image pulls
        for (attempt in 0 until 600) {
            if (isStopped) return Result.success()
            val res = repo.fetchJobStatus(jobId)
            val job = res.getOrNull()
            if (job != null) {
                consecutiveErrors = 0
                when (job.status) {
                    "done" -> {
                        notifier.notify(
                            "job_${job.id}",
                            "✓ ${job.target} complete",
                            job.message ?: job.detail.ifBlank { "Operation finished successfully" }
                        )
                        return Result.success()
                    }
                    "failed" -> {
                        notifier.notify(
                            "job_${job.id}",
                            "✕ ${job.target} failed",
                            job.error ?: job.detail.ifBlank { "Operation failed" }
                        )
                        return Result.success()
                    }
                }
            } else {
                consecutiveErrors++
                if (consecutiveErrors >= 15) {
                    return Result.retry()
                }
            }
            delay(3_000L)
        }
        return Result.success()
    }

    companion object {
        const val KEY_JOB_ID = "job_id"

        fun uniqueWorkName(jobId: String): String = "job_watch_$jobId"

        fun enqueue(context: Context, jobId: String) {
            val req = OneTimeWorkRequestBuilder<JobWatcherWorker>()
                .setInputData(workDataOf(KEY_JOB_ID to jobId))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(uniqueWorkName(jobId), ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(context: Context, jobId: String) {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(uniqueWorkName(jobId))
        }
    }
}
