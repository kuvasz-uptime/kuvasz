package com.kuvaszuptime.kuvasz.services.export

import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentDto
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentSortField
import com.kuvaszuptime.kuvasz.models.dto.incident.numericMonitorId
import com.kuvaszuptime.kuvasz.models.monitor.targetLabel
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.repositories.IncidentListFilter
import com.kuvaszuptime.kuvasz.repositories.IncidentRepository
import com.kuvaszuptime.kuvasz.repositories.SharedMonitorRepository
import com.kuvaszuptime.kuvasz.util.CsvColumn
import com.kuvaszuptime.kuvasz.util.appendCsvHeader
import com.kuvaszuptime.kuvasz.util.appendCsvRow
import com.kuvaszuptime.kuvasz.util.getCurrentTimestamp
import com.kuvaszuptime.kuvasz.util.getDurationOfEvent
import jakarta.inject.Singleton
import java.time.temporal.ChronoUnit

@Singleton
class CsvExportService(
    private val incidentRepository: IncidentRepository,
    private val sharedMonitorRepository: SharedMonitorRepository,
) {

    /**
     * Writes the incidents that match the [filter] to the [output], without keeping all of them in the memory.
     */
    fun writeIncidents(filter: IncidentListFilter, sorting: Sorting<IncidentSortField>, output: Appendable) {
        val now = getCurrentTimestamp()

        output.appendCsvHeader(INCIDENT_COLUMNS)
        incidentRepository.fetchIncidentsInBatches(filter, sorting, BATCH_SIZE) { incidents, txCtx ->
            val monitors = sharedMonitorRepository.findByIds(incidents.map { it.numericMonitorId }, txCtx)
            incidents.forEach { incident ->
                val row = IncidentRow(
                    incident = incident,
                    target = monitors[incident.numericMonitorId]?.targetLabel(),
                    durationSeconds = getDurationOfEvent(
                        isMonitorEnabled = incident.isMonitorEnabled,
                        startedAt = incident.startedAt,
                        endedAt = incident.endedAt,
                        updatedAt = incident.updatedAt,
                        now = now,
                    ),
                )
                output.appendCsvRow(row, INCIDENT_COLUMNS)
            }
        }
    }

    private class IncidentRow(val incident: IncidentDto, val target: String?, val durationSeconds: Long)

    private companion object {
        const val BATCH_SIZE = 500

        val INCIDENT_COLUMNS = listOf<CsvColumn<IncidentRow>>(
            CsvColumn("incident_type") { it.incident.incidentType },
            CsvColumn("event_id") { it.incident.eventId },
            CsvColumn("status") { it.incident.status },
            CsvColumn("monitor_id") { it.incident.monitorId },
            CsvColumn("monitor_name") { it.incident.monitorName },
            CsvColumn("monitor_display_name") { it.incident.monitorDisplayName },
            CsvColumn("monitor_enabled") { it.incident.isMonitorEnabled },
            CsvColumn("target") { it.target },
            CsvColumn("started_at") { it.incident.startedAt.toInstant().truncatedTo(ChronoUnit.SECONDS) },
            CsvColumn("ended_at") { it.incident.endedAt?.toInstant()?.truncatedTo(ChronoUnit.SECONDS) },
            CsvColumn("duration_seconds") { it.durationSeconds },
            CsvColumn("details") { it.incident.details },
        )
    }
}
