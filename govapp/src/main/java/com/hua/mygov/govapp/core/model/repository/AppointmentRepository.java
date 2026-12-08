package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.Appointment;
import com.hua.mygov.govapp.core.model.enums.Appointmentstatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    // Λιστα  με  τα   appointment  του user
    List<Appointment> findByUserId(Long userId);

    List<Appointment> findByUserIdOrderByDateDescStartTimeDesc(Long userId);

    // BR-03: μόνο δικό του -> αλλιώς 404
    Optional<Appointment> findByIdAndUserId(Long id, Long userId);

    // Λιστα  με appointment ανα  department
    List<Appointment> findByDepartmentId(Long departmentId);

    // Λιστα  appointments ανα  ημερομηνια
    List<Appointment> findByDate(LocalDate date);

    // Λιστα appointments   με  βαση status
    List<Appointment> findByStatus(Appointmentstatus status);

    // Λιστα appointments με βαση  department και ημερομηνια
    List<Appointment> findByDepartmentIdAndDate(Long departmentId, LocalDate date);

    List<Appointment> findByDepartmentIdAndDateAndStatus(Long departmentId, LocalDate date, Appointmentstatus status);

    List<Appointment> findByDepartmentIdOrderByDateAscStartTimeAsc(Long departmentId);

    // Γρήγορος έλεγχος επικάλυψης. ΔΕΝ αρκεί υπό ταυτοχρονισμό· την τελική εγγύηση δίνει το exclusion constraint.
    @Query("""
            select count(a) > 0 from Appointment a
            where a.department.id = :departmentId and a.date = :date
              and a.status = com.hua.mygov.govapp.core.model.enums.Appointmentstatus.SCHEDULED
              and a.startTime < :endTime and a.endTime > :startTime
            """)
    boolean existsOverlapping(@Param("departmentId") Long departmentId,
                              @Param("date") LocalDate date,
                              @Param("startTime") LocalTime startTime,
                              @Param("endTime") LocalTime endTime);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findByIdForUpdate(@Param("id") Long id);
}
