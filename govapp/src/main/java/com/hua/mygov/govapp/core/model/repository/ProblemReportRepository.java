package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ProblemReport;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProblemReportRepository extends JpaRepository<ProblemReport, Long> {
    List<ProblemReport> findByUser(User user);
    List<ProblemReport> findByUserId(Long userId);
    List<ProblemReport> findByUserIdOrderByCreatedAtDesc(Long userId);

    // BR-03
    Optional<ProblemReport> findByIdAndUserId(Long id, Long userId);

    List<ProblemReport> findByDepartment(Department department);
    List<ProblemReport> findByDepartmentId(Long departmentId);
    List<ProblemReport> findByDepartmentIdOrderByCreatedAtDesc(Long departmentId);

    List<ProblemReport> findByEmployee(User employee);
    List<ProblemReport> findByEmployeeId(Long employeeId);

    List<ProblemReport> findByProblemstatus(Problemstatus problemstatus);

    List<ProblemReport> findByDepartmentIdAndProblemstatus(Long departmentId, Problemstatus problemstatus);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ProblemReport r where r.id = :id")
    Optional<ProblemReport> findByIdForUpdate(@Param("id") Long id);

    @Query("select r.problemstatus, count(r) from ProblemReport r group by r.problemstatus")
    List<Object[]> countByStatus();
}
