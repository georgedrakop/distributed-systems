package com.hua.mygov.govapp.core.service.features.appointment.helpers;

import com.hua.mygov.govapp.core.model.entity.*;

import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Υπολογισμοί χρόνου για τα ραντεβού (UC-07, UC-12): έναρξη ραντεβού, επικάλυψη με slot, λεπτά από τα μεσάνυχτα.
 * Καθαρές συναρτήσεις, χωρίς εξαρτήσεις.
 */
public final class AppointmentTimes {

    private AppointmentTimes() {
    }

    public static LocalDateTime startOf(Appointment a) {
        return LocalDateTime.of(a.getDate(), a.getStartTime());
    }

    public static boolean overlaps(Appointment a, LocalTime start, LocalTime end) {
        return a.getStartTime().isBefore(end) && a.getEndTime().isAfter(start);
    }

    public static int minutes(LocalTime t) {
        return t.getHour() * 60 + t.getMinute();
    }
}
