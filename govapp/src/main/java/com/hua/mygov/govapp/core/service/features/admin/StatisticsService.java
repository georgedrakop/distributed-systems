package com.hua.mygov.govapp.core.service.features.admin;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DepartmentStats;
import com.hua.mygov.govapp.core.service.model.ServiceResults.Statistics;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * UC-16 στατιστικά για τον Admin. Μόνο για ADMIN (T19, T20). Μόνο αναγνώσεις.
 */
@Service
public class StatisticsService {

    private final ApplicationRepository applicationRepository;
    private final ProblemReportRepository reportRepository;
    private final ActorLoader actors;

    public StatisticsService(ApplicationRepository applicationRepository,
                             ProblemReportRepository reportRepository,
                             ActorLoader actors) {
        this.applicationRepository = applicationRepository;
        this.reportRepository = reportRepository;
        this.actors = actors;
    }

    // ------------------------------------------------------------------ UC-16 στατιστικά

    @Transactional(readOnly = true)
    public Statistics statistics(Long adminId) {
        actors.requireRole(adminId, Role.ADMIN);
        return computeStatistics();
    }

    /**
     * Ο ίδιος υπολογισμός χωρίς έλεγχο ρόλου, για κώδικα που τρέχει χωρίς συνδεδεμένο χρήστη
     * ή που έχει ήδη ελέγξει ότι ο χρήστης είναι ADMIN.
     */
    @Transactional(readOnly = true)
    public Statistics computeStatistics() {
        Map<Applicationstatus, Long> byStatus = new EnumMap<>(Applicationstatus.class);
        for (Applicationstatus s : Applicationstatus.values()) {
            byStatus.put(s, 0L);
        }
        for (Object[] row : applicationRepository.countByStatus()) {
            byStatus.put((Applicationstatus) row[0], ((Number) row[1]).longValue());
        }

        Map<Long, Long> overdueByDep = new HashMap<>();
        for (Object[] row : applicationRepository.countOverdueByDepartment()) {
            overdueByDep.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        Map<Long, long[]> counts = new LinkedHashMap<>();   // [pending, approved, rejected]
        Map<Long, String> names = new HashMap<>();
        for (Object[] row : applicationRepository.countByDepartmentAndStatus()) {
            Long depId = ((Number) row[0]).longValue();
            names.put(depId, (String) row[1]);
            long[] c = counts.computeIfAbsent(depId, k -> new long[3]);
            long n = ((Number) row[3]).longValue();
            switch ((Applicationstatus) row[2]) {
                case PENDING -> c[0] += n;
                case APPROVED -> c[1] += n;
                case REJECTED -> c[2] += n;
            }
        }
        List<DepartmentStats> byDepartment = new ArrayList<>();
        counts.forEach((depId, c) -> byDepartment.add(new DepartmentStats(
                depId, names.get(depId), c[0], c[1], c[2], overdueByDep.getOrDefault(depId, 0L))));

        // Μέσος χρόνος απόφασης σε ώρες
        long decided = 0;
        long totalSeconds = 0;
        for (Object[] row : applicationRepository.findDecisionTimes()) {
            Instant submitted = (Instant) row[0];
            Instant decidedAt = (Instant) row[1];
            if (submitted != null && decidedAt != null) {
                totalSeconds += Duration.between(submitted, decidedAt).getSeconds();
                decided++;
            }
        }
        Double avgHours = decided == 0 ? null : totalSeconds / 3600.0 / decided;

        long overdueTotal = overdueByDep.values().stream().mapToLong(Long::longValue).sum();

        Map<Problemstatus, Long> reports = new EnumMap<>(Problemstatus.class);
        for (Problemstatus s : Problemstatus.values()) {
            reports.put(s, 0L);
        }
        for (Object[] row : reportRepository.countByStatus()) {
            reports.put((Problemstatus) row[0], ((Number) row[1]).longValue());
        }

        return new Statistics(byStatus, byDepartment, avgHours, overdueTotal, reports);
    }
}