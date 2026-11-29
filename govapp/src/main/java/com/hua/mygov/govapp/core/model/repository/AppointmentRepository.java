package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.Appointment;
import com.hua.mygov.govapp.core.model.enums.Appointmentstatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.time.LocalDate;

@Repository
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    // Λιστα  με  τα   appointment  του user
    List<Appointment> findByUserId(Long userId);

    // Λιστα  με appointment ανα  department
    List<Appointment> findByDepartmentId(Long departmentId);

    // Λιστα  appointments ανα  ημερομηνια
    List<Appointment> findByDate(LocalDate date);

    // Λιστα appointments   με  βαση status
    List<Appointment> findByStatus(Appointmentstatus status);

    // Λιστα appointments με βαση  department και ημερομηνια
    List<Appointment> findByDepartmentIdAndDate(
            Long departmentId, LocalDate date);
}
