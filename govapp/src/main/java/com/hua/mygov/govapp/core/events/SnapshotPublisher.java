package com.hua.mygov.govapp.core.events;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ProblemReport;
import com.hua.mygov.govapp.core.model.repository.ApplicationRepository;
import com.hua.mygov.govapp.core.model.repository.DepartmentRepository;
import com.hua.mygov.govapp.core.model.repository.ProblemReportRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Συγχρονισμός του stats-worker με τη βάση: ένα {@code DEPARTMENT_SNAPSHOT} ανά τμήμα με όλα τα αιτήματα και
 * τις αναφορές του. Χρειάζεται για ό,τι υπήρχε πριν ξεκινήσει ο worker, ή για ό,τι χάθηκε όσο ο Kafka ήταν κάτω.
 * Ο worker αντικαθιστά την εικόνα του τμήματος, εκτός από εγγραφές νεότερες από το snapshot.
 */
@Service
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class SnapshotPublisher {

    private final ApplicationRepository applications;
    private final ProblemReportRepository reports;
    private final DepartmentRepository departments;
    private final BusinessEventProducer producer;
    private final Clock clock;

    public SnapshotPublisher(ApplicationRepository applications, ProblemReportRepository reports,
                             DepartmentRepository departments, BusinessEventProducer producer, Clock clock) {
        this.applications = applications;
        this.reports = reports;
        this.departments = departments;
        this.producer = producer;
        this.clock = clock;
    }

    /**
     * Στέλνει ένα snapshot ανά τμήμα και περιμένει έως 10 s να τα δεχτεί ο Kafka.
     *
     * @return πόσα snapshots στάλθηκαν
     */
    @Transactional(readOnly = true)
    public int publishAll() throws Exception {
        Instant now = clock.instant();
        Map<Long, Department> byId = new LinkedHashMap<>();
        departments.findAll().forEach(d -> byId.put(d.getId(), d));

        Map<Long, List<Application>> appsByDep = new LinkedHashMap<>();
        for (Application a : applications.findAll()) {
            Department d = BusinessEvent.departmentOf(a);
            appsByDep.computeIfAbsent(d == null ? null : d.getId(), k -> new ArrayList<>()).add(a);
        }
        Map<Long, List<ProblemReport>> reportsByDep = new LinkedHashMap<>();
        for (ProblemReport r : reports.findAll()) {
            reportsByDep.computeIfAbsent(r.getDepartment() == null ? null : r.getDepartment().getId(),
                    k -> new ArrayList<>()).add(r);
        }

        List<Long> keys = new ArrayList<>(byId.keySet());
        if (appsByDep.containsKey(null) || reportsByDep.containsKey(null)) {
            keys.add(null);
        }
        List<CompletableFuture<?>> sent = new ArrayList<>();
        for (Long depId : keys) {
            BusinessEvent snapshot = BusinessEvent.departmentSnapshot(
                    depId == null ? null : byId.get(depId),
                    appsByDep.getOrDefault(depId, List.of()),
                    reportsByDep.getOrDefault(depId, List.of()),
                    now);
            sent.add(producer.send(snapshot));
        }
        CompletableFuture.allOf(sent.toArray(CompletableFuture[]::new)).get(10, TimeUnit.SECONDS);
        return sent.size();
    }
}
