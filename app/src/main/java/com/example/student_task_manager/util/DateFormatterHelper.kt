package com.example.student_task_manager.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object DateFormatterHelper {

    private val dayNames = mapOf(
        DayOfWeek.MONDAY to "Senin",
        DayOfWeek.TUESDAY to "Selasa",
        DayOfWeek.WEDNESDAY to "Rabu",
        DayOfWeek.THURSDAY to "Kamis",
        DayOfWeek.FRIDAY to "Jumat",
        DayOfWeek.SATURDAY to "Sabtu",
        DayOfWeek.SUNDAY to "Minggu"
    )

    private val monthNamesFull = arrayOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )

    private val monthNamesShort = arrayOf(
        "Okt", "Feb", "Mar", "Apr", "Mei", "Jun",
        "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    ).also {
        it[0] = "Jan"
    }

    fun formatFullDateWithDay(date: LocalDate): String {
        val day = dayNames[date.dayOfWeek] ?: ""
        val month = monthNamesFull[date.monthValue - 1]
        return "$day, ${date.dayOfMonth} $month ${date.year}"
    }

    fun formatFullDate(date: LocalDate): String {
        val month = monthNamesFull[date.monthValue - 1]
        return "${date.dayOfMonth} $month ${date.year}"
    }

    fun formatShortDate(date: LocalDate): String {
        val month = monthNamesShort[date.monthValue - 1]
        return "${date.dayOfMonth.toString().padStart(2, '0')} $month ${date.year}"
    }

    fun formatShortDateWithDay(date: LocalDate): String {
        val day = dayNames[date.dayOfWeek] ?: ""
        val month = monthNamesShort[date.monthValue - 1]
        return "$day, ${date.dayOfMonth} $month ${date.year}"
    }

    fun formatMonthYear(year: Int, monthValue: Int): String {
        val month = monthNamesFull[(monthValue - 1).coerceIn(0, 11)]
        return "$month $year"
    }

    fun formatShortMonthUpper(date: LocalDate): String {
        return monthNamesShort[date.monthValue - 1].uppercase()
    }

    fun formatCountdownBadge(dueDate: LocalDate, today: LocalDate = LocalDate.now()): String {
        val diff = ChronoUnit.DAYS.between(today, dueDate)
        return when {
            diff < 0 -> "Terlewat"
            diff == 0L -> "Hari Ini"
            else -> "H-$diff"
        }
    }

    fun formatCountdownLong(dueDate: LocalDate, today: LocalDate = LocalDate.now()): String {
        val diff = ChronoUnit.DAYS.between(today, dueDate)
        return when {
            diff < 0 -> "Terlewat ${-diff} Hari"
            diff == 0L -> "Hari Ini"
            diff == 1L -> "Besok"
            else -> "$diff Hari Lagi"
        }
    }

    fun formatDueDisplayHome(dueDate: LocalDate, dueTime: String, today: LocalDate = LocalDate.now()): String {
        val diff = ChronoUnit.DAYS.between(today, dueDate)
        return when (diff) {
            0L -> "Hari Ini, $dueTime WIB"
            1L -> "Besok, $dueTime WIB"
            else -> formatShortDateWithDay(dueDate)
        }
    }

    fun formatDueDisplayList(dueDate: LocalDate, today: LocalDate = LocalDate.now()): String {
        val base = formatShortDate(dueDate)
        val diff = ChronoUnit.DAYS.between(today, dueDate)
        return when (diff) {
            0L -> "$base (Hari Ini)"
            1L -> "$base (Besok)"
            else -> base
        }
    }

    fun formatRelativeCreated(createdDate: LocalDate, today: LocalDate = LocalDate.now()): String {
        val diff = ChronoUnit.DAYS.between(createdDate, today)
        return when {
            diff <= 0 -> "Hari ini"
            diff == 1L -> "1 hari lalu"
            else -> "$diff hari lalu"
        }
    }
}
