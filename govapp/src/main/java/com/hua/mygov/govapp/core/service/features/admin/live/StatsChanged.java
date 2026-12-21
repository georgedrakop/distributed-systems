package com.hua.mygov.govapp.core.service.features.admin.live;

/**
 * Κάτι άλλαξε που επηρεάζει τα στατιστικά του admin (αίτημα, αναφορά, εκπρόθεσμα).
 * Δημοσιεύεται μέσα στη συναλλαγή που έκανε την αλλαγή, με το ApplicationEventPublisher του Spring.
 *
 * @param departmentId το τμήμα που αφορά, ή {@code null} όταν αφορά πολλά (π.χ. μαζική σήμανση εκπρόθεσμων)
 * @param what         σύντομη περιγραφή, π.χ. {@code application.APPROVED}, {@code report.RESOLVED}
 */
public record StatsChanged(Long departmentId, String what) {
}
