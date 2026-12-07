package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.ServiceSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.DayOfWeek;
import java.util.List;

@Repository
public interface ServiceScheduleRepository extends JpaRepository<ServiceSchedule, Long> {
    List<ServiceSchedule> findByDepartmentIdOrderByDayOfWeekAscOpenTimeAsc(Long departmentId);

    List<ServiceSchedule> findByDepartmentIdAndDayOfWeekOrderByOpenTimeAsc(Long departmentId, DayOfWeek dayOfWeek);

    @Modifying
    @Query("delete from ServiceSchedule s where s.department.id = :departmentId")
    void deleteByDepartmentId(@Param("departmentId") Long departmentId);
}
