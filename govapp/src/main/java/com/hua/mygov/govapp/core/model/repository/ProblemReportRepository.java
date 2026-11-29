package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ProblemReport;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface ProblemReportRepository extends JpaRepository<ProblemReport, Long> {
    List<ProblemReport> findByUser(User user);
    List<ProblemReport> findByUserId(Long userId);

    List<ProblemReport> findByDepartment(Department department);
    List<ProblemReport> findByDepartmentId(Long departmentId);

    List<ProblemReport> findByEmployee(User employee);
    List<ProblemReport> findByEmployeeId(Long employeeId);

    List<ProblemReport> findByProblemstatus(Problemstatus problemstatus);

    List<ProblemReport> findByDepartmentIdAndProblemstatus(Long departmentId, Problemstatus problemstatus);


}
