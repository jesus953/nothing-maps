package com.nothingmaps.core.domain.place

import com.nothingmaps.core.model.OpenState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Intérprete del subconjunto sencillo de `opening_hours` de OSM: `24/7`, reglas separadas por `;` con días
 * (`Mo-Fr`, `Sa,Su`, `Mo,We-Fr`) y tramos horarios (`09:00-14:00,17:00-20:00`, también de madrugada
 * `22:00-02:00`) o `off`/`closed`. Las reglas posteriores sustituyen a las anteriores en los días que cubren (como
 * en OSM). Festivos (`PH`/`SH`) se ignoran. Reglas por temporada (`Oct 01-Jun 30 Mo-Sa 09:00-22:00`, `Jul-Sep …`,
 * `Dec 24-26 off`) se aplican solo si la fecha que se pasa a [parse] cae dentro (un supermercado real, 7-oct). Todo lo
 * demás (semanas, `sunrise`, comentarios…) hace que [parse] devuelva `null`: la ficha enseña el texto tal cual.
 */
class OpeningHours private constructor(private val byDay: Map<DayOfWeek, List<IntRange>>) {

    /** Minutos desde las 00:00 del día; el fin puede pasar de 1440 (cruza la medianoche). */
    private fun rangesOf(day: DayOfWeek): List<IntRange> = byDay[day].orEmpty()

    /** Abierto las 24 h los 7 días. */
    val isAlwaysOpen: Boolean
        get() = DayOfWeek.entries.all { d -> rangesOf(d).any { it.first == 0 && it.last + 1 >= MINUTES_PER_DAY } }

    /** Estado en [now] con el próximo cambio (cierre si abierto, apertura si cerrado); `nextChange` es `null` en 24/7. */
    fun stateAt(now: LocalDateTime): OpenState {
        if (isAlwaysOpen) return OpenState(isOpen = true, nextChange = null)
        val day = now.dayOfWeek
        val nowMin = now.hour * 60 + now.minute
        // Tramos en minutos absolutos desde las 00:00 de hoy (ayer = negativos), de ayer a dentro de 8 días.
        val all = (-1..8).flatMap { offset ->
            rangesOf(day.plus(offset.toLong())).map { (it.first + offset * MINUTES_PER_DAY) to (it.last + 1 + offset * MINUTES_PER_DAY) }
        }.sortedBy { it.first }
        val current = all.firstOrNull { nowMin >= it.first && nowMin < it.second }
        if (current != null) {
            var end = current.second
            while (true) { // une tramos contiguos (00:00-24:00 seguido de 00:00-18:00…)
                val next = all.firstOrNull { it.first <= end && it.second > end } ?: break
                end = next.second
            }
            // Cerrar justo a medianoche cuenta como «hoy a las 00:00», no como mañana.
            return OpenState(isOpen = true, nextChange = minuteToTime(end)).withDay(day, Math.floorDiv(end - 1, MINUTES_PER_DAY))
        }
        val next = all.filter { it.first > nowMin }.minByOrNull { it.first }
            ?: return OpenState(isOpen = false, nextChange = null)
        return OpenState(isOpen = false, nextChange = minuteToTime(next.first)).withDay(day, Math.floorDiv(next.first, MINUTES_PER_DAY))
    }

    private fun OpenState.withDay(today: DayOfWeek, offset: Int): OpenState = when {
        offset <= 0 -> this
        offset == 1 -> copy(nextChangeTomorrow = true)
        else -> copy(nextChangeDay = today.plus(offset.toLong()))
    }

    private fun minuteToTime(m: Int): LocalTime {
        val normalized = ((m % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
        return LocalTime.of(normalized / 60, normalized % 60)
    }

    companion object {
        private const val MINUTES_PER_DAY = 24 * 60

        private val DAY_CODES = mapOf(
            "Mo" to DayOfWeek.MONDAY, "Tu" to DayOfWeek.TUESDAY, "We" to DayOfWeek.WEDNESDAY, "Th" to DayOfWeek.THURSDAY,
            "Fr" to DayOfWeek.FRIDAY, "Sa" to DayOfWeek.SATURDAY, "Su" to DayOfWeek.SUNDAY,
        )
        private val TIME_RANGE = Regex("""^(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})$""")

        /**
         * `null` si el texto usa algo fuera del subconjunto que se sabe interpretar. [on]: fecha para las reglas por
         * temporada (sin ella, un texto con temporadas no se interpreta).
         */
        fun parse(raw: String?, on: LocalDate? = null): OpeningHours? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return null
            if (text == "24/7") return OpeningHours(DayOfWeek.entries.associateWith { listOf(0 until MINUTES_PER_DAY) })
            val byDay = mutableMapOf<DayOfWeek, List<IntRange>>()
            var anyRule = false
            for (ruleText in text.split(';')) {
                val rule = ruleText.trim()
                if (rule.isEmpty()) continue
                val season = SEASON.find(rule)
                val ruleBody = if (season != null) {
                    val date = on ?: return null
                    val inSeason = seasonContains(season, date) ?: return null
                    anyRule = true
                    if (!inSeason) continue
                    rule.substring(season.range.last + 1).trim()
                } else {
                    rule
                }
                val parsed = parseRule(ruleBody) ?: return null
                anyRule = true
                for (d in parsed.days) byDay[d] = parsed.ranges
            }
            return if (anyRule) OpeningHours(byDay.toMap()) else null
        }

        private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

        /** Temporada al principio de la regla: `Oct 01-Jun 30`, `Jul-Sep`, `Dec 24-26`, `Aug`. */
        private val SEASON = Regex("""^(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)(?:\s+(\d{1,2}))?(?:\s*-\s*(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)?\s*(\d{1,2})?)?(?=\s|:|$)""")

        /** ¿[date] cae en la temporada? Las que cruzan el año (Oct-Jun) valen. `null` si no se entiende. */
        private fun seasonContains(m: MatchResult, date: LocalDate): Boolean? {
            val (fromMonthS, fromDayS, toMonthS, toDayS) = m.destructured
            val fromMonth = MONTHS.indexOf(fromMonthS) + 1
            val fromDay = fromDayS.toIntOrNull() ?: 1
            val toMonth = if (toMonthS.isNotEmpty()) MONTHS.indexOf(toMonthS) + 1 else fromMonth
            val toDay = when {
                toDayS.isNotEmpty() -> toDayS.toInt()
                toMonthS.isEmpty() && fromDayS.isNotEmpty() -> fromDay // `Dec 24`: un solo día
                else -> 31 // `Jul-Sep` o `Aug`: hasta fin de mes
            }
            if (fromDay !in 1..31 || toDay !in 1..31) return null
            val today = date.monthValue * 100 + date.dayOfMonth
            val start = fromMonth * 100 + fromDay
            val end = toMonth * 100 + toDay
            return if (start <= end) today in start..end else today >= start || today <= end
        }

        private class Rule(val days: Set<DayOfWeek>, val ranges: List<IntRange>)

        private fun parseRule(rule: String): Rule? {
            if (rule.contains('"') || rule.contains("sunrise") || rule.contains("sunset") || rule.contains("week")) return null
            // Separa el selector de días (letras, comas y guiones) del resto.
            val tokens = rule.split(Regex("\\s+"), limit = 2)
            val first = tokens[0]
            val daySelector: String?
            val rest: String
            if (first.firstOrNull()?.isLetter() == true && first.lowercase() != "off" && first.lowercase() != "closed" && first != "24/7") {
                daySelector = first
                rest = tokens.getOrElse(1) { "" }.trim()
            } else {
                daySelector = null
                rest = rule
            }
            val days: Set<DayOfWeek> = if (daySelector == null) {
                DayOfWeek.entries.toSet()
            } else {
                parseDays(daySelector) ?: return null
            }
            val ranges: List<IntRange> = when {
                rest.isEmpty() -> return null
                rest.equals("off", true) || rest.equals("closed", true) -> emptyList()
                rest == "24/7" -> listOf(0 until MINUTES_PER_DAY)
                else -> parseTimes(rest) ?: return null
            }
            return Rule(days, ranges)
        }

        /** `null` = no entendido; vacío = solo festivos (se ignora). */
        private fun parseDays(selector: String): Set<DayOfWeek>? {
            val result = linkedSetOf<DayOfWeek>()
            var onlyHolidays = true
            for (item in selector.split(',')) {
                if (item == "PH" || item == "SH") continue
                onlyHolidays = false
                val bounds = item.split('-')
                val from = DAY_CODES[bounds[0]] ?: return null
                if (bounds.size == 1) {
                    result += from
                } else if (bounds.size == 2) {
                    val to = DAY_CODES[bounds[1]] ?: return null
                    var d = from
                    result += d
                    var guard = 0
                    while (d != to && guard++ < 7) {
                        d = d.plus(1)
                        result += d
                    }
                } else {
                    return null
                }
            }
            // Solo festivos (PH/SH): conjunto vacío, la regla no cambia ningún día.
            return if (onlyHolidays) emptySet() else result
        }

        private fun parseTimes(text: String): List<IntRange>? {
            val ranges = mutableListOf<IntRange>()
            for (part in text.split(',')) {
                val m = TIME_RANGE.matchEntire(part.trim()) ?: return null
                val sh = m.groupValues[1].toInt()
                val sm = m.groupValues[2].toInt()
                val eh = m.groupValues[3].toInt()
                val em = m.groupValues[4].toInt()
                if (sh > 24 || eh > 24 || sm > 59 || em > 59) return null
                val start = sh * 60 + sm
                var end = eh * 60 + em
                if (end <= start) end += MINUTES_PER_DAY // de madrugada: 22:00-02:00
                ranges += start until end
            }
            return ranges.sortedBy { it.first }
        }
    }
}
