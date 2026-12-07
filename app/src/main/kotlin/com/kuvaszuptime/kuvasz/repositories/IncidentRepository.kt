package com.kuvaszuptime.kuvasz.repositories

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.Tables.SSL_EVENT
import com.kuvaszuptime.kuvasz.jooq.enums.SslStatus
import com.kuvaszuptime.kuvasz.jooq.enums.UptimeStatus
import com.kuvaszuptime.kuvasz.jooq.tables.DnsMonitor.DNS_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.DnsUptimeEvent.DNS_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.DockerMonitor.DOCKER_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.DockerUptimeEvent.DOCKER_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.HttpMonitor.HTTP_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.HttpUptimeEvent.HTTP_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.IcmpMonitor.ICMP_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.IcmpUptimeEvent.ICMP_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.PushMonitor.PUSH_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.PushUptimeEvent.PUSH_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.jooq.tables.TcpMonitor.TCP_MONITOR
import com.kuvaszuptime.kuvasz.jooq.tables.TcpUptimeEvent.TCP_UPTIME_EVENT
import com.kuvaszuptime.kuvasz.models.IncidentType
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentDto
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentSortField
import com.kuvaszuptime.kuvasz.models.dto.incident.IncidentStatus
import com.kuvaszuptime.kuvasz.models.dto.pagination.PagedResult
import com.kuvaszuptime.kuvasz.models.handlers.IntegrationID
import com.kuvaszuptime.kuvasz.models.pagination.PageRequest
import com.kuvaszuptime.kuvasz.models.pagination.Sorting
import com.kuvaszuptime.kuvasz.util.fetchPage
import com.kuvaszuptime.kuvasz.util.sortedIn
import com.kuvaszuptime.kuvasz.util.unionAll
import jakarta.inject.Singleton
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.SortField
import org.jooq.Table
import org.jooq.TableField
import org.jooq.impl.DSL
import org.jooq.kotlin.and
import java.time.Duration
import java.time.OffsetDateTime

@Suppress("TooManyFunctions")
@Singleton
class IncidentRepository(private val dslContext: DSLContext) {

    /**
     * Fetches incidents, sorted by their update date in descending order,
     * optionally filtered by [monitorId] and/or [period], and whether to include resolved incidents.
     * Returns monitor-type agnostic incident data.
     *
     * @param monitorId Optional ID of the monitor to filter incidents.
     * @param period Optional duration to filter incidents that were open during this time frame.
     * @param includeResolved Whether to include resolved incidents.
     * @param includeSslIncidents Whether to include the SSL incidents too, not only the uptime ones.
     * @param types Optional types of the incidents to return, every type if null.
     *
     * @return List of [IncidentDto] matching the criteria.
     */
    fun getIncidents(
        monitorId: Long? = null,
        period: Duration? = null,
        includeResolved: Boolean,
        includeSslIncidents: Boolean = true,
        types: Set<IncidentType>? = null,
    ): List<IncidentDto> {
        val orderFieldName = DSL.name(IncidentDto::updatedAt.name)
        val selects = incidentSelects(
            monitorId = monitorId,
            period = period?.let(::untilNow),
            states = includeResolved.toIncidentStates(),
            includeSslIncidents = includeSslIncidents,
            includeDisabled = false,
            types = types,
        )
        if (selects.isEmpty()) return emptyList()
        val incidents = selects.unionAll().asTable("incident")

        return dslContext
            .selectFrom(incidents)
            .orderBy(DSL.field(orderFieldName).desc())
            .fetchInto(IncidentDto::class.java)
    }

    /**
     * Fetches a page of the incidents that match the [filter]. The incidents with the same value are sorted by their
     * type and the ID of their event, which identify them.
     */
    fun getIncidentsPage(
        filter: IncidentListFilter,
        sorting: Sorting<IncidentSortField>,
        pageRequest: PageRequest,
    ): PagedResult<IncidentDto> {
        val incidents = filteredIncidents(filter)
        val condition = incidentListCondition(incidents, filter)

        return dslContext
            .selectFrom(incidents)
            .where(condition)
            .fetchPage(
                countQuery = dslContext.selectCount().from(incidents).where(condition),
                pageRequest = pageRequest,
                orderBy = incidentListOrder(incidents, sorting),
                type = IncidentDto::class.java,
            )
    }

    /**
     * Fetches every incident that matches the [filter], in the same order as [getIncidentsPage] pages them, and passes
     * them to [onBatch] in batches, so there is only a single batch of them in the memory at a time. The queries of
     * [onBatch] should use the context it gets, which spares a second connection.
     */
    fun fetchIncidentsInBatches(
        filter: IncidentListFilter,
        sorting: Sorting<IncidentSortField>,
        batchSize: Int,
        onBatch: (List<IncidentDto>, DSLContext) -> Unit,
    ) {
        val incidents = filteredIncidents(filter)

        // PostgreSQL ignores the fetch size without a transaction, and returns all the rows at once
        dslContext.transaction { config ->
            val txCtx = config.dsl()
            txCtx
                .selectFrom(incidents)
                .where(incidentListCondition(incidents, filter))
                .orderBy(incidentListOrder(incidents, sorting))
                .fetchSize(batchSize)
                .fetchLazy()
                .use { cursor ->
                    generateSequence { cursor.fetchNext(batchSize).into(IncidentDto::class.java).ifEmpty { null } }
                        .forEach { batch -> onBatch(batch, txCtx) }
                }
        }
    }

    /**
     * The incidents of the [filter], optionally narrowed to a single type (selected on its own, without the UNION ALL
     * of every type), but not yet to the [incidentListCondition].
     */
    private fun filteredIncidents(filter: IncidentListFilter): Table<*> =
        incidentSelects(
            monitorId = filter.monitorId,
            period = OpenPeriod(filter.from, filter.to),
            states = filter.includeResolved.toIncidentStates(),
            includeSslIncidents = true,
            includeDisabled = filter.includeDisabled,
            types = filter.type?.let { setOf(it) },
        ).unionAll().asTable("incident")

    private fun incidentListCondition(incidents: Table<*>, filter: IncidentListFilter): Condition =
        monitorNameCondition(incidents, filter.name).and(openAfterCondition(incidents, filter.from))

    /**
     * An unresolved incident of a disabled monitor was only open until its last update, like in getEffectiveEndOfEvent,
     * otherwise it would be listed in every later period.
     */
    private fun openAfterCondition(incidents: Table<*>, from: OffsetDateTime): Condition {
        val isMonitorEnabled = incidents.field(IncidentDto::isMonitorEnabled.name, Boolean::class.javaObjectType)
        val endedAt = incidents.field(IncidentDto::endedAt.name, OffsetDateTime::class.java)
        val updatedAt = incidents.field(IncidentDto::updatedAt.name, OffsetDateTime::class.java)

        return DSL.or(
            checkNotNull(isMonitorEnabled).isTrue,
            checkNotNull(endedAt).isNotNull,
            checkNotNull(updatedAt).greaterThan(from),
        )
    }

    private fun monitorNameCondition(incidents: Table<*>, name: String?): Condition =
        containsIgnoreCaseCondition(
            listOf(
                incidents.incidentField(IncidentDto::monitorName.name),
                incidents.incidentField(IncidentDto::monitorDisplayName.name),
            ),
            name,
        )

    private fun incidentListOrder(incidents: Table<*>, sorting: Sorting<IncidentSortField>): List<SortField<*>> =
        listOf(
            sorting.field.toField(incidents).sortedIn(sorting.order),
            incidents.incidentField(IncidentDto::incidentType.name).asc(),
            checkNotNull(incidents.field(IncidentDto::eventId.name)).asc(),
        )

    private fun Table<*>.incidentField(name: String): Field<String> = checkNotNull(field(name, String::class.java))

    private fun IncidentSortField.toField(incidents: Table<*>): Field<*> = checkNotNull(
        when (this) {
            IncidentSortField.ID -> incidents.field(IncidentDto::eventId.name)
            IncidentSortField.MONITOR_NAME -> effectiveNameField(
                incidents.incidentField(IncidentDto::monitorName.name),
                incidents.incidentField(IncidentDto::monitorDisplayName.name),
            )
            IncidentSortField.INCIDENT_TYPE -> incidents.field(IncidentDto::incidentType.name)
            IncidentSortField.STATUS -> incidents.field(IncidentDto::status.name)
            IncidentSortField.STARTED_AT -> incidents.field(IncidentDto::startedAt.name)
            IncidentSortField.ENDED_AT -> incidents.field(IncidentDto::endedAt.name)
            IncidentSortField.UPDATED_AT -> incidents.field(IncidentDto::updatedAt.name)
        }
    )

    /**
     * Fetches the incidents of every monitor that were resolved during the given [period], the latest resolved one
     * first, but only [limit] of them.
     */
    fun getLatestResolvedIncidents(
        period: Duration,
        limit: Int,
        includeSslIncidents: Boolean = true,
    ): List<IncidentDto> {
        val endedAt = DSL.field(DSL.name(IncidentDto::endedAt.name))
        // Every type is ordered and limited on its own too, so each of them can stop after its latest incidents, read
        // through the index of their end, instead of every incident of the period being collected and sorted first
        val incidents = incidentSelects(
            monitorId = null,
            period = untilNow(period),
            states = IncidentStates.RESOLVED,
            includeSslIncidents = includeSslIncidents,
            includeDisabled = false,
        )
            .map { it.orderBy(endedAt.desc()).limit(limit) }
            .unionAll()
            .asTable("incident")

        return dslContext
            .selectFrom(incidents)
            .orderBy(endedAt.desc())
            .limit(limit)
            .fetchInto(IncidentDto::class.java)
    }

    /**
     * Fetches the incidents of a monitor that were open at any point between [from] and [to] ([to] can be open), the
     * earliest first, regardless of the monitor being enabled.
     */
    fun getIncidentsOfMonitorBetween(
        incidentType: IncidentType,
        monitorId: Long,
        from: OffsetDateTime,
        to: OffsetDateTime?,
    ): List<IncidentDto> = dslContext
        .incidentSelect(incidentType, monitorId, OpenPeriod(from, to), IncidentStates.ALL)
        .orderBy(
            DSL.field(DSL.name(IncidentDto::startedAt.name)).asc(),
            DSL.field(DSL.name(IncidentDto::eventId.name)).asc(),
        )
        .fetchInto(IncidentDto::class.java)

    /**
     * Fetches a single incident by its type and the ID of its event, regardless of its monitor being enabled, unlike
     * the lists. Returns null if there is no such event, or it's not an incident (e.g. an UP event).
     */
    fun getIncident(incidentType: IncidentType, eventId: Long): IncidentDto? =
        dslContext.incidentSelect(
            incidentType = incidentType,
            monitorId = null,
            period = null,
            states = IncidentStates.ALL,
            eventId = eventId,
        ).fetchOneInto(IncidentDto::class.java)

    /**
     * The integrations that were notified when the [incident] started, and when it was resolved. The latter are
     * recorded on the event that ended the incident, which started at the very same time.
     */
    fun getNotifiedIntegrations(incident: IncidentDto): NotifiedIntegrations {
        val table = incidentEventTables.getValue(incident.incidentType)
        val resolvingEvent = incident.endedAt?.let { endedAt ->
            table.monitorId.eq(incident.monitorId).and(table.startedAt.eq(endedAt))
        }
        val integrationsByEventId = dslContext
            .select(table.id, table.integrations)
            .from(table.events)
            .where(DSL.or(listOfNotNull(table.id.eq(incident.eventId), resolvingEvent)))
            .fetchMap(table.id, table.integrations)

        return NotifiedIntegrations(
            started = integrationsByEventId[incident.eventId].orEmpty().toList(),
            resolved = incident.endedAt?.let {
                integrationsByEventId.filterKeys { eventId -> eventId != incident.eventId }
                    .values
                    .firstOrNull()
                    .orEmpty()
                    .toList()
            },
        )
    }

    /**
     * Finds the ID of the event of the monitor that started at the given time, i.e. the event that was persisted from
     * a just dispatched monitor event. For SSL, it's any SSL event, not only the invalid ones (the incidents).
     */
    fun findEventIdStartedAt(incidentType: IncidentType, monitorId: Long, startedAt: OffsetDateTime): Long? {
        val table = incidentEventTables.getValue(incidentType)

        return dslContext
            .select(table.id)
            .from(table.events)
            .where(table.monitorId.eq(monitorId))
            .and(table.startedAt.eq(startedAt))
            .limit(1)
            .fetchOne(table.id)
    }

    private fun DSLContext.incidentSelect(
        incidentType: IncidentType,
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeDisabled: Boolean = false,
        eventId: Long? = null,
    ) = when (incidentType) {
        IncidentType.HTTP -> httpUptimeIncidentSelect(monitorId, period, states, includeDisabled, eventId)
        IncidentType.SSL -> sslIncidentsSelect(monitorId, period, states, includeDisabled, eventId)
        IncidentType.PUSH -> pushUptimeIncidentSelect(monitorId, period, states, includeDisabled, eventId)
        IncidentType.ICMP -> icmpUptimeIncidentSelect(monitorId, period, states, includeDisabled, eventId)
        IncidentType.TCP -> tcpUptimeIncidentSelect(monitorId, period, states, includeDisabled, eventId)
        IncidentType.DNS -> dnsUptimeIncidentSelect(monitorId, period, states, includeDisabled, eventId)
        IncidentType.DOCKER -> dockerUptimeIncidentSelect(monitorId, period, states, includeDisabled, eventId)
    }

    /** The incidents of every requested type, each of them selected on its own. */
    private fun incidentSelects(
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeSslIncidents: Boolean,
        includeDisabled: Boolean,
        types: Set<IncidentType>? = null,
    ) = IncidentType.entries
        .filter { type -> types == null || type in types }
        .filter { type -> includeSslIncidents || type != IncidentType.SSL }
        .map { type -> dslContext.incidentSelect(type, monitorId, period, states, includeDisabled) }

    @Suppress("IgnoredReturnValue")
    private fun DSLContext.httpUptimeIncidentSelect(
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeDisabled: Boolean,
        eventId: Long?,
    ) = this
        .select(
            HTTP_MONITOR.ID.`as`(IncidentDto::monitorId.name),
            HTTP_MONITOR.NAME.`as`(IncidentDto::monitorName.name),
            HTTP_MONITOR.DISPLAY_NAME.`as`(IncidentDto::monitorDisplayName.name),
            HTTP_MONITOR.ENABLED.`as`(IncidentDto::isMonitorEnabled.name),
            DSL.inline(IncidentType.HTTP.name).`as`(IncidentDto::incidentType.name),
            HTTP_UPTIME_EVENT.ID.`as`(IncidentDto::eventId.name),
            DSL.`when`(HTTP_UPTIME_EVENT.ENDED_AT.isNull, IncidentStatus.ONGOING.name)
                .otherwise(IncidentStatus.RESOLVED.name).`as`(IncidentDto::status.name),
            HTTP_UPTIME_EVENT.ERROR.`as`(IncidentDto::details.name),
            HTTP_UPTIME_EVENT.STARTED_AT.`as`(IncidentDto::startedAt.name),
            HTTP_UPTIME_EVENT.ENDED_AT.`as`(IncidentDto::endedAt.name),
            HTTP_UPTIME_EVENT.UPDATED_AT.`as`(IncidentDto::updatedAt.name),
        )
        .from(HTTP_UPTIME_EVENT)
        .join(HTTP_MONITOR).on(HTTP_UPTIME_EVENT.MONITOR_ID.eq(HTTP_MONITOR.ID))
        .where(HTTP_UPTIME_EVENT.STATUS.eq(UptimeStatus.DOWN))
        .apply {
            when {
                eventId != null -> and(HTTP_UPTIME_EVENT.ID.eq(eventId))
                monitorId != null -> and(HTTP_MONITOR.ID.eq(monitorId))
                !includeDisabled -> and(HTTP_MONITOR.ENABLED.isTrue)
            }
            and(incidentStatesCondition(HTTP_UPTIME_EVENT.STARTED_AT, HTTP_UPTIME_EVENT.ENDED_AT, period, states))
        }

    @Suppress("IgnoredReturnValue")
    private fun DSLContext.pushUptimeIncidentSelect(
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeDisabled: Boolean,
        eventId: Long?,
    ) = this
        .select(
            PUSH_MONITOR.ID.`as`(IncidentDto::monitorId.name),
            PUSH_MONITOR.NAME.`as`(IncidentDto::monitorName.name),
            PUSH_MONITOR.DISPLAY_NAME.`as`(IncidentDto::monitorDisplayName.name),
            PUSH_MONITOR.ENABLED.`as`(IncidentDto::isMonitorEnabled.name),
            DSL.inline(IncidentType.PUSH.name).`as`(IncidentDto::incidentType.name),
            PUSH_UPTIME_EVENT.ID.`as`(IncidentDto::eventId.name),
            DSL.`when`(PUSH_UPTIME_EVENT.ENDED_AT.isNull, IncidentStatus.ONGOING.name)
                .otherwise(IncidentStatus.RESOLVED.name).`as`(IncidentDto::status.name),
            PUSH_UPTIME_EVENT.ERROR.`as`(IncidentDto::details.name),
            PUSH_UPTIME_EVENT.STARTED_AT.`as`(IncidentDto::startedAt.name),
            PUSH_UPTIME_EVENT.ENDED_AT.`as`(IncidentDto::endedAt.name),
            PUSH_UPTIME_EVENT.UPDATED_AT.`as`(IncidentDto::updatedAt.name),
        )
        .from(PUSH_UPTIME_EVENT)
        .join(PUSH_MONITOR).on(PUSH_UPTIME_EVENT.MONITOR_ID.eq(PUSH_MONITOR.ID))
        .where(PUSH_UPTIME_EVENT.STATUS.eq(UptimeStatus.DOWN))
        .apply {
            when {
                eventId != null -> and(PUSH_UPTIME_EVENT.ID.eq(eventId))
                monitorId != null -> and(PUSH_MONITOR.ID.eq(monitorId))
                !includeDisabled -> and(PUSH_MONITOR.ENABLED.isTrue)
            }
            and(incidentStatesCondition(PUSH_UPTIME_EVENT.STARTED_AT, PUSH_UPTIME_EVENT.ENDED_AT, period, states))
        }

    @Suppress("IgnoredReturnValue")
    private fun DSLContext.icmpUptimeIncidentSelect(
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeDisabled: Boolean,
        eventId: Long?,
    ) = this
        .select(
            ICMP_MONITOR.ID.`as`(IncidentDto::monitorId.name),
            ICMP_MONITOR.NAME.`as`(IncidentDto::monitorName.name),
            ICMP_MONITOR.DISPLAY_NAME.`as`(IncidentDto::monitorDisplayName.name),
            ICMP_MONITOR.ENABLED.`as`(IncidentDto::isMonitorEnabled.name),
            DSL.inline(IncidentType.ICMP.name).`as`(IncidentDto::incidentType.name),
            ICMP_UPTIME_EVENT.ID.`as`(IncidentDto::eventId.name),
            DSL.`when`(ICMP_UPTIME_EVENT.ENDED_AT.isNull, IncidentStatus.ONGOING.name)
                .otherwise(IncidentStatus.RESOLVED.name).`as`(IncidentDto::status.name),
            ICMP_UPTIME_EVENT.ERROR.`as`(IncidentDto::details.name),
            ICMP_UPTIME_EVENT.STARTED_AT.`as`(IncidentDto::startedAt.name),
            ICMP_UPTIME_EVENT.ENDED_AT.`as`(IncidentDto::endedAt.name),
            ICMP_UPTIME_EVENT.UPDATED_AT.`as`(IncidentDto::updatedAt.name),
        )
        .from(ICMP_UPTIME_EVENT)
        .join(ICMP_MONITOR).on(ICMP_UPTIME_EVENT.MONITOR_ID.eq(ICMP_MONITOR.ID))
        .where(ICMP_UPTIME_EVENT.STATUS.eq(UptimeStatus.DOWN))
        .apply {
            when {
                eventId != null -> and(ICMP_UPTIME_EVENT.ID.eq(eventId))
                monitorId != null -> and(ICMP_MONITOR.ID.eq(monitorId))
                !includeDisabled -> and(ICMP_MONITOR.ENABLED.isTrue)
            }
            and(incidentStatesCondition(ICMP_UPTIME_EVENT.STARTED_AT, ICMP_UPTIME_EVENT.ENDED_AT, period, states))
        }

    @Suppress("IgnoredReturnValue")
    private fun DSLContext.tcpUptimeIncidentSelect(
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeDisabled: Boolean,
        eventId: Long?,
    ) = this
        .select(
            TCP_MONITOR.ID.`as`(IncidentDto::monitorId.name),
            TCP_MONITOR.NAME.`as`(IncidentDto::monitorName.name),
            TCP_MONITOR.DISPLAY_NAME.`as`(IncidentDto::monitorDisplayName.name),
            TCP_MONITOR.ENABLED.`as`(IncidentDto::isMonitorEnabled.name),
            DSL.inline(IncidentType.TCP.name).`as`(IncidentDto::incidentType.name),
            TCP_UPTIME_EVENT.ID.`as`(IncidentDto::eventId.name),
            DSL.`when`(TCP_UPTIME_EVENT.ENDED_AT.isNull, IncidentStatus.ONGOING.name)
                .otherwise(IncidentStatus.RESOLVED.name).`as`(IncidentDto::status.name),
            TCP_UPTIME_EVENT.ERROR.`as`(IncidentDto::details.name),
            TCP_UPTIME_EVENT.STARTED_AT.`as`(IncidentDto::startedAt.name),
            TCP_UPTIME_EVENT.ENDED_AT.`as`(IncidentDto::endedAt.name),
            TCP_UPTIME_EVENT.UPDATED_AT.`as`(IncidentDto::updatedAt.name),
        )
        .from(TCP_UPTIME_EVENT)
        .join(TCP_MONITOR).on(TCP_UPTIME_EVENT.MONITOR_ID.eq(TCP_MONITOR.ID))
        .where(TCP_UPTIME_EVENT.STATUS.eq(UptimeStatus.DOWN))
        .apply {
            when {
                eventId != null -> and(TCP_UPTIME_EVENT.ID.eq(eventId))
                monitorId != null -> and(TCP_MONITOR.ID.eq(monitorId))
                !includeDisabled -> and(TCP_MONITOR.ENABLED.isTrue)
            }
            and(incidentStatesCondition(TCP_UPTIME_EVENT.STARTED_AT, TCP_UPTIME_EVENT.ENDED_AT, period, states))
        }

    @Suppress("IgnoredReturnValue")
    private fun DSLContext.dockerUptimeIncidentSelect(
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeDisabled: Boolean,
        eventId: Long?,
    ) = this
        .select(
            DOCKER_MONITOR.ID.`as`(IncidentDto::monitorId.name),
            DOCKER_MONITOR.NAME.`as`(IncidentDto::monitorName.name),
            DOCKER_MONITOR.DISPLAY_NAME.`as`(IncidentDto::monitorDisplayName.name),
            DOCKER_MONITOR.ENABLED.`as`(IncidentDto::isMonitorEnabled.name),
            DSL.inline(IncidentType.DOCKER.name).`as`(IncidentDto::incidentType.name),
            DOCKER_UPTIME_EVENT.ID.`as`(IncidentDto::eventId.name),
            DSL.`when`(DOCKER_UPTIME_EVENT.ENDED_AT.isNull, IncidentStatus.ONGOING.name)
                .otherwise(IncidentStatus.RESOLVED.name).`as`(IncidentDto::status.name),
            DSL.`when`(DOCKER_UPTIME_EVENT.IMAGE.isNull, DOCKER_UPTIME_EVENT.ERROR)
                .otherwise(
                    DSL.concat(
                        DOCKER_UPTIME_EVENT.ERROR,
                        DSL.inline(" · ${Messages.dockerImageLabel()}: "),
                        DOCKER_UPTIME_EVENT.IMAGE,
                    )
                )
                .`as`(IncidentDto::details.name),
            DOCKER_UPTIME_EVENT.STARTED_AT.`as`(IncidentDto::startedAt.name),
            DOCKER_UPTIME_EVENT.ENDED_AT.`as`(IncidentDto::endedAt.name),
            DOCKER_UPTIME_EVENT.UPDATED_AT.`as`(IncidentDto::updatedAt.name),
        )
        .from(DOCKER_UPTIME_EVENT)
        .join(DOCKER_MONITOR).on(DOCKER_UPTIME_EVENT.MONITOR_ID.eq(DOCKER_MONITOR.ID))
        .where(DOCKER_UPTIME_EVENT.STATUS.eq(UptimeStatus.DOWN))
        .apply {
            when {
                eventId != null -> and(DOCKER_UPTIME_EVENT.ID.eq(eventId))
                monitorId != null -> and(DOCKER_MONITOR.ID.eq(monitorId))
                !includeDisabled -> and(DOCKER_MONITOR.ENABLED.isTrue)
            }
            and(incidentStatesCondition(DOCKER_UPTIME_EVENT.STARTED_AT, DOCKER_UPTIME_EVENT.ENDED_AT, period, states))
        }

    @Suppress("IgnoredReturnValue")
    private fun DSLContext.dnsUptimeIncidentSelect(
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeDisabled: Boolean,
        eventId: Long?,
    ) = this
        .select(
            DNS_MONITOR.ID.`as`(IncidentDto::monitorId.name),
            DNS_MONITOR.NAME.`as`(IncidentDto::monitorName.name),
            DNS_MONITOR.DISPLAY_NAME.`as`(IncidentDto::monitorDisplayName.name),
            DNS_MONITOR.ENABLED.`as`(IncidentDto::isMonitorEnabled.name),
            DSL.inline(IncidentType.DNS.name).`as`(IncidentDto::incidentType.name),
            DNS_UPTIME_EVENT.ID.`as`(IncidentDto::eventId.name),
            DSL.`when`(DNS_UPTIME_EVENT.ENDED_AT.isNull, IncidentStatus.ONGOING.name)
                .otherwise(IncidentStatus.RESOLVED.name).`as`(IncidentDto::status.name),
            DNS_UPTIME_EVENT.ERROR.`as`(IncidentDto::details.name),
            DNS_UPTIME_EVENT.STARTED_AT.`as`(IncidentDto::startedAt.name),
            DNS_UPTIME_EVENT.ENDED_AT.`as`(IncidentDto::endedAt.name),
            DNS_UPTIME_EVENT.UPDATED_AT.`as`(IncidentDto::updatedAt.name),
        )
        .from(DNS_UPTIME_EVENT)
        .join(DNS_MONITOR).on(DNS_UPTIME_EVENT.MONITOR_ID.eq(DNS_MONITOR.ID))
        .where(DNS_UPTIME_EVENT.STATUS.eq(UptimeStatus.DOWN))
        .apply {
            when {
                eventId != null -> and(DNS_UPTIME_EVENT.ID.eq(eventId))
                monitorId != null -> and(DNS_MONITOR.ID.eq(monitorId))
                !includeDisabled -> and(DNS_MONITOR.ENABLED.isTrue)
            }
            and(incidentStatesCondition(DNS_UPTIME_EVENT.STARTED_AT, DNS_UPTIME_EVENT.ENDED_AT, period, states))
        }

    @Suppress("IgnoredReturnValue")
    private fun DSLContext.sslIncidentsSelect(
        monitorId: Long?,
        period: OpenPeriod?,
        states: IncidentStates,
        includeDisabled: Boolean,
        eventId: Long?,
    ) = this
        .select(
            HTTP_MONITOR.ID.`as`(IncidentDto::monitorId.name),
            HTTP_MONITOR.NAME.`as`(IncidentDto::monitorName.name),
            HTTP_MONITOR.DISPLAY_NAME.`as`(IncidentDto::monitorDisplayName.name),
            DSL.field(HTTP_MONITOR.ENABLED.and(HTTP_MONITOR.SSL_CHECK_ENABLED))
                .`as`(IncidentDto::isMonitorEnabled.name),
            DSL.inline(IncidentType.SSL.name).`as`(IncidentDto::incidentType.name),
            SSL_EVENT.ID.`as`(IncidentDto::eventId.name),
            DSL.`when`(SSL_EVENT.ENDED_AT.isNull, IncidentStatus.ONGOING.name)
                .otherwise(IncidentStatus.RESOLVED.name).`as`(IncidentDto::status.name),
            SSL_EVENT.ERROR.`as`(IncidentDto::details.name),
            SSL_EVENT.STARTED_AT.`as`(IncidentDto::startedAt.name),
            SSL_EVENT.ENDED_AT.`as`(IncidentDto::endedAt.name),
            SSL_EVENT.UPDATED_AT.`as`(IncidentDto::updatedAt.name),
        )
        .from(SSL_EVENT)
        .join(HTTP_MONITOR).on(SSL_EVENT.MONITOR_ID.eq(HTTP_MONITOR.ID))
        .where(SSL_EVENT.STATUS.eq(SslStatus.INVALID))
        .apply {
            when {
                eventId != null -> and(SSL_EVENT.ID.eq(eventId))
                monitorId != null -> and(HTTP_MONITOR.ID.eq(monitorId))
                !includeDisabled -> and(HTTP_MONITOR.ENABLED.isTrue).and(HTTP_MONITOR.SSL_CHECK_ENABLED.isTrue)
            }
            and(incidentStatesCondition(SSL_EVENT.STARTED_AT, SSL_EVENT.ENDED_AT, period, states))
        }

    private class IncidentEventTable(
        val id: TableField<*, Long>,
        val monitorId: TableField<*, Long>,
        val startedAt: TableField<*, OffsetDateTime>,
        val integrations: TableField<*, Array<IntegrationID>>,
    ) {
        val events: Table<*> = checkNotNull(id.table)
    }

    private val incidentEventTables = IncidentType.entries.associateWith { type ->
        when (type) {
            IncidentType.HTTP -> IncidentEventTable(
                HTTP_UPTIME_EVENT.ID,
                HTTP_UPTIME_EVENT.MONITOR_ID,
                HTTP_UPTIME_EVENT.STARTED_AT,
                HTTP_UPTIME_EVENT.INTEGRATIONS,
            )

            IncidentType.SSL -> IncidentEventTable(
                SSL_EVENT.ID,
                SSL_EVENT.MONITOR_ID,
                SSL_EVENT.STARTED_AT,
                SSL_EVENT.INTEGRATIONS,
            )

            IncidentType.PUSH -> IncidentEventTable(
                PUSH_UPTIME_EVENT.ID,
                PUSH_UPTIME_EVENT.MONITOR_ID,
                PUSH_UPTIME_EVENT.STARTED_AT,
                PUSH_UPTIME_EVENT.INTEGRATIONS,
            )

            IncidentType.ICMP -> IncidentEventTable(
                ICMP_UPTIME_EVENT.ID,
                ICMP_UPTIME_EVENT.MONITOR_ID,
                ICMP_UPTIME_EVENT.STARTED_AT,
                ICMP_UPTIME_EVENT.INTEGRATIONS,
            )

            IncidentType.TCP -> IncidentEventTable(
                TCP_UPTIME_EVENT.ID,
                TCP_UPTIME_EVENT.MONITOR_ID,
                TCP_UPTIME_EVENT.STARTED_AT,
                TCP_UPTIME_EVENT.INTEGRATIONS,
            )

            IncidentType.DNS -> IncidentEventTable(
                DNS_UPTIME_EVENT.ID,
                DNS_UPTIME_EVENT.MONITOR_ID,
                DNS_UPTIME_EVENT.STARTED_AT,
                DNS_UPTIME_EVENT.INTEGRATIONS,
            )

            IncidentType.DOCKER -> IncidentEventTable(
                DOCKER_UPTIME_EVENT.ID,
                DOCKER_UPTIME_EVENT.MONITOR_ID,
                DOCKER_UPTIME_EVENT.STARTED_AT,
                DOCKER_UPTIME_EVENT.INTEGRATIONS,
            )
        }
    }

    /** Which incidents are fetched: the ongoing ones, the resolved ones or all of them. */
    private enum class IncidentStates { ONGOING, RESOLVED, ALL }

    private fun Boolean.toIncidentStates() = if (this) IncidentStates.ALL else IncidentStates.ONGOING

    private class OpenPeriod(val from: OffsetDateTime?, val to: OffsetDateTime?)

    private fun untilNow(period: Duration) = OpenPeriod(from = periodStart(period), to = null)

    /**
     * The condition of the incidents in the given [states] that were open at any point during the [period], written
     * so that it can use the index of [endedAt], instead of scanning every event.
     */
    private fun incidentStatesCondition(
        startedAt: Field<OffsetDateTime>,
        endedAt: Field<OffsetDateTime>,
        period: OpenPeriod?,
        states: IncidentStates,
    ): Condition {
        val ongoing = endedAt.isNull
        val resolved = period?.from
            ?.let { endedAt.greaterThan(it) }
            ?: endedAt.isNotNull
        val startedByEnd = period?.to?.let { startedAt.lessOrEqual(it) } ?: DSL.noCondition()
        val stateCondition = when (states) {
            IncidentStates.ONGOING -> ongoing
            IncidentStates.RESOLVED -> resolved
            IncidentStates.ALL -> if (period?.from == null) DSL.noCondition() else ongoing.or(resolved)
        }
        return stateCondition.and(startedByEnd)
    }
}

/**
 * The filters of the incident list: the incidents that were open at any time between [from] and [to] (until now if
 * [to] is null). Without a [monitorId], only the incidents of the enabled monitors are returned, unless
 * [includeDisabled] is set (an SSL incident's monitor is enabled if its SSL check is enabled too).
 */
data class IncidentListFilter(
    val monitorId: Long?,
    val from: OffsetDateTime,
    val to: OffsetDateTime?,
    val includeResolved: Boolean,
    val includeDisabled: Boolean,
    val type: IncidentType?,
    val name: String?,
)

data class NotifiedIntegrations(
    val started: List<IntegrationID>,
    val resolved: List<IntegrationID>?,
)
