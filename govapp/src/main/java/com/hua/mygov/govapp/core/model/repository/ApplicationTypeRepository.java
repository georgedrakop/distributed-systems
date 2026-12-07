package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ApplicationTypeRepository extends JpaRepository<ApplicationType, Long> {
    Optional<ApplicationType> findByName(String name);

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, Long id);

    List<ApplicationType> findByDepartmentId(Long departmentId);

    // UC-03: κατάλογος μόνο ενεργών τύπων
    List<ApplicationType> findByActiveTrueOrderByNameAsc();
}
