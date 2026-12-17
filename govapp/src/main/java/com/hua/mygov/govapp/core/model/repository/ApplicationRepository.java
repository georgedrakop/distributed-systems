package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Modifying;


import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface ApplicationRepository extends JpaRepository<Application, Long> {
    //  βρισκουμε αιτησεις  που  ανηκουν σε  user
    List<Application> findByUserId(Long userId);

    List<Application> findByUserIdOrderBySubmittedAtDesc(Long userId);

    // BR-03: ανάκτηση μόνο αν ανήκει στον πολίτη -> αλλιώς 404 χωρίς διαρροή ύπαρξης
    Optional<Application> findByIdAndUserId(Long id, Long userId);

    // με  βαση  τον  αριθμο προτοκωλου
    Optional<Application> findByProtocolnumber(String protocolnumber);

    // ελεγχος  για  αν  υπαρχει αριθμο προτοκωλου
    boolean existsByProtocolnumber(String protocolnumber);

    // παιρνουμε  το application type
    List<Application> findByApplicationtypeId(Long applicationTypeId);

    boolean existsByApplicationtypeId(Long applicationTypeId);

    List<Application> findByStatus(Applicationstatus status);

    /**
     * Integration API: αιτήματα μιας κατάστασης ανά σελίδα. Το EntityGraph φέρνει πολίτη, τύπο και υπάλληλο
     * στο ίδιο SELECT (με JOIN), ώστε να μη γίνεται ένα επιπλέον query για κάθε γραμμή της σελίδας (N+1).
     */
    @EntityGraph(attributePaths = {"user", "user.department", "applicationtype", "applicationtype.department",
            "assignedEmployee", "assignedEmployee.department"})
    Page<Application> findByStatus(Applicationstatus status, Pageable pageable);

    // A2
    Optional<Application> findByIdempotencyKey(String idempotencyKey);

    // TX-2 / BR-02: SELECT ... FOR UPDATE ώστε δύο υπάλληλοι να μην αποφασίσουν ταυτόχρονα
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.id = :id")
    Optional<Application> findByIdForUpdate(@Param("id") Long id);

    // UC-08: λίστα τμήματος με προαιρετικά φίλτρα (null = χωρίς φίλτρο)
    @Query("""
            select a from Application a
            where a.applicationtype.department.id = :departmentId
              and (:typeId is null or a.applicationtype.id = :typeId)
              and (:status is null or a.status = :status)
              and (:fromTs is null or a.submittedAt >= :fromTs)
              and (:toTs is null or a.submittedAt < :toTs)
              and (:overdue is null or a.overdue = :overdue)
              and (:assigneeId is null or a.assignedEmployee.id = :assigneeId)
            order by a.submittedAt desc
            """)
    List<Application> searchForDepartment(@Param("departmentId") Long departmentId,
                                          @Param("typeId") Long typeId,
                                          @Param("status") Applicationstatus status,
                                          @Param("fromTs") Instant fromTs,
                                          @Param("toTs") Instant toTs,
                                          @Param("overdue") Boolean overdue,
                                          @Param("assigneeId") Long assigneeId);

    // UC-17: υποψήφια εκπρόθεσμα (μόνο μη ολοκληρωμένα)
    List<Application> findByStatusAndOverdueFalse(Applicationstatus status);

    /**
     * UC-17: σημειώνει εκπρόθεσμα με ΕΝΑ UPDATE που αλλάζει μόνο τη στήλη overdue και ξαναελέγχει μέσα
     * στη βάση ότι το αίτημα είναι ακόμα PENDING. Έτσι μια απόφαση ή ανάθεση που έγινε στο μεταξύ δεν
     * χάνεται (χωρίς lost update από το dirty checking, που θα έγραφε όλες τις στήλες με παλιές τιμές).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Application a set a.overdue = true
            where a.id in :ids
              and a.status = com.hua.mygov.govapp.core.model.enums.Applicationstatus.PENDING
              and a.overdue = false
            """)
    int markOverdue(@Param("ids") List<Long> ids);

    // UC-16: στατιστικά
    @Query("select a.status, count(a) from Application a group by a.status")
    List<Object[]> countByStatus();

    @Query("""
            select d.id, d.name, a.status, count(a)
            from Application a join a.applicationtype t join t.department d
            group by d.id, d.name, a.status
            """)
    List<Object[]> countByDepartmentAndStatus();

    @Query("""
            select d.id, count(a)
            from Application a join a.applicationtype t join t.department d
            where a.overdue = true and a.status = com.hua.mygov.govapp.core.model.enums.Applicationstatus.PENDING
            group by d.id
            """)
    List<Object[]> countOverdueByDepartment();

    @Query("select a.submittedAt, a.decidedAt from Application a where a.decidedAt is not null")
    List<Object[]> findDecisionTimes();

    @Modifying
    @Query("""
       update Application a
       set a.overdue = true
       where a.id in :ids
         and a.status = com.hua.mygov.govapp.core.model.enums.Applicationstatus.PENDING
         and a.overdue = false
       """)
    int markOverdue(@Param("ids") List<Long> ids);
}
