package com.example.automation.runtime

import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

object CronSchedule {
    fun next(expression: String, after: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime {
        val fields = expression.trim().split(Regex("\\s+"))
        require(fields.size == 5) { "Cron must have five fields: minute hour day month weekday" }
        val minute = CronField(fields[0], 0, 59)
        val hour = CronField(fields[1], 0, 23)
        val dayOfMonth = CronField(fields[2], 1, 31)
        val month = CronField(fields[3], 1, 12)
        val dayOfWeek = CronField(fields[4], 0, 7, normalizeSunday = true)
        var candidate = after.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)
        val limit = candidate.plusYears(5)
        while (candidate.isBefore(limit)) {
            if (!month.matches(candidate.monthValue)) {
                candidate = candidate.plusDays(1).withHour(0).withMinute(0)
                continue
            }
            val domMatches = dayOfMonth.matches(candidate.dayOfMonth)
            val dowMatches = dayOfWeek.matches(candidate.dayOfWeek.value % 7)
            val dayMatches = when {
                dayOfMonth.isWildcard && dayOfWeek.isWildcard -> true
                dayOfMonth.isWildcard -> dowMatches
                dayOfWeek.isWildcard -> domMatches
                else -> domMatches || dowMatches
            }
            if (!dayMatches) {
                candidate = candidate.plusDays(1).withHour(0).withMinute(0)
                continue
            }
            if (!hour.matches(candidate.hour)) {
                candidate = candidate.plusHours(1).withMinute(0)
                continue
            }
            if (!minute.matches(candidate.minute)) {
                candidate = candidate.plusMinutes(1)
                continue
            }
            return candidate
        }
        error("Cron expression has no matching time within five years")
    }

    private class CronField(
        expression: String,
        private val minimum: Int,
        private val maximum: Int,
        private val normalizeSunday: Boolean = false,
    ) {
        val isWildcard = expression == "*"
        private val allowed: Set<Int> = expression.split(',').flatMap { item ->
            val pieces = item.split('/')
            require(pieces.size <= 2) { "Invalid cron field '$expression'" }
            val step = pieces.getOrNull(1)?.toIntOrNull() ?: 1
            require(step > 0) { "Cron step must be positive" }
            val range = pieces[0]
            val bounds = when {
                range == "*" -> minimum..maximum
                range.contains('-') -> {
                    val endpoints = range.split('-')
                    require(endpoints.size == 2) { "Invalid cron range '$range'" }
                    val start = endpoints[0].toIntOrNull() ?: error("Invalid cron value '$range'")
                    val end = endpoints[1].toIntOrNull() ?: error("Invalid cron value '$range'")
                    require(start <= end) { "Invalid cron range '$range'" }
                    start..end
                }
                else -> {
                    val value = range.toIntOrNull() ?: error("Invalid cron value '$range'")
                    value..value
                }
            }
            require(range == "*" || bounds.first >= minimum && bounds.last <= maximum) {
                "Cron value '$range' is out of range"
            }
            bounds.filterIndexed { index, _ -> index % step == 0 }
        }.map { if (normalizeSunday && it == 7) 0 else it }.toSet()

        fun matches(value: Int): Boolean = value in allowed
    }
}
