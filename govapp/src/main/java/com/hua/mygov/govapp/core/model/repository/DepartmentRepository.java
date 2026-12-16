package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.Department;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DepartmentRepository extends JpaRepository<Department, Long>{
    Optional<Department> findByName(String name);
    boolean existsByName(String name);

    /**
     * SELECT ... FOR UPDATE στη γραμμή του τμήματος (όπως το lockById του DS-Lab-OfficeHours).
     * Κλειδώνει τον «γονέα» ώστε οι αλλαγές στα «παιδιά» του (ωράριο) να γίνονται μία-μία.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Department d where d.id = :id")
    Optional<Department> lockById(@Param("id") Long id);
}
