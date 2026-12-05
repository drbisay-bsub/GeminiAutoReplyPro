package com.drbisay.geminiautoreply.service

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import com.drbisay.geminiautoreply.model.DetectedAppointment
import java.text.SimpleDateFormat
import java.util.Locale

object CalendarHelper {

    fun openInGoogleCalendar(context: Context, appointment: DetectedAppointment) {
        val startMillis = parseDateMillis(appointment.dateIso)
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, appointment.title)
            if (appointment.location.isNotBlank()) {
                putExtra(CalendarContract.Events.EVENT_LOCATION, appointment.location)
            }
            val desc = buildString {
                append("Contact WhatsApp : ${appointment.contactName}")
                if (appointment.notes.isNotBlank()) {
                    append("\nNotes : ${appointment.notes}")
                }
                if (appointment.dateIso.isNotBlank()) {
                    append("\nDate détectée : ${appointment.dateIso}")
                }
            }
            putExtra(CalendarContract.Events.DESCRIPTION, desc)
            if (startMillis != null) {
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + 60 * 60 * 1000L)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun parseDateMillis(dateIso: String): Long? {
        if (dateIso.isBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd'T'HH:mm",
            "dd/MM/yyyy HH:mm",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.FRANCE).parse(dateIso.trim())
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return null
    }
}
