package com.example.data.model

data class DeviceCalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val ownerAccount: String,
    val color: Int,
    val isPrimary: Boolean,
    val accessLevel: Int
) {
    val isWritable: Boolean
        get() = accessLevel >= android.provider.CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
}

data class ExternalCalendarEvent(
    val eventId: Long,
    val instanceBeginMs: Long,
    val instanceEndMs: Long,
    val title: String,
    val description: String,
    val location: String,
    val calendarId: Long,
    val calendarDisplayName: String,
    val accountName: String,
    val calendarColor: Int,
    val allDay: Boolean,
    val dateStr: String,
    val startTimeStr: String,
    val endTimeStr: String
)
