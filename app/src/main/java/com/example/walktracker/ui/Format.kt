package com.example.walktracker.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatKm(meters: Double): String =
    String.format(Locale.US, "%.2f km", meters / 1000.0)

fun formatElapsed(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

fun formatPaceOf(ms: Long, meters: Double): String {
    if (meters < 50) return "--:--"
    val secPerKm = (ms / 1000.0) / (meters / 1000.0)
    return String.format(Locale.US, "%d:%02d /km", (secPerKm / 60).toInt(), (secPerKm % 60).toInt())
}

fun formatDate(ms: Long): String =
    SimpleDateFormat("EEE d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))