package io.github.mgs1994.nodevigil.ui

import io.github.mgs1994.nodevigil.data.model.ServiceStatus
import io.github.mgs1994.nodevigil.data.repository.ConnectionMode
import io.github.mgs1994.nodevigil.data.repository.ServerConfig
import io.github.mgs1994.nodevigil.data.repository.ServerRepository
import io.github.mgs1994.nodevigil.ui.components.MultiServerSummary
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal object MultiServerGridFetcher {
    suspend fun fetchAll(
        baseConfig: ServerConfig,
        repositoryFactory: (ServerConfig) -> ServerRepository
    ): Map<String, MultiServerSummary> = coroutineScope {
        baseConfig.profiles.map { prof ->
            async {
                val cfg = baseConfig.copy(
                    useDemoMode = false,
                    connectionMode = ConnectionMode.AGENT,
                    baseUrl = prof.baseUrl,
                    fallbackUrl = prof.fallbackUrl,
                    authToken = prof.authToken
                )
                val summary = repositoryFactory(cfg).fetchSnapshot().fold(
                    onSuccess = { snap ->
                        val running = snap.services.count { it.status == ServiceStatus.RUNNING }
                        MultiServerSummary(
                            profileId = prof.id,
                            online = true,
                            cpuPercent = snap.server.cpuUsagePercent,
                            memoryPercent = snap.server.memoryUsageFraction * 100f,
                            diskPercent = snap.server.diskUsageFraction * 100f,
                            runningContainers = running,
                            totalContainers = snap.services.size
                        )
                    },
                    onFailure = { err ->
                        MultiServerSummary(
                            profileId = prof.id,
                            online = false,
                            error = err.message ?: "Unreachable"
                        )
                    }
                )
                prof.id to summary
            }
        }.awaitAll().toMap()
    }
}
