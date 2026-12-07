package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.DocumentRequirement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DocumentRequirementRepository extends JpaRepository<DocumentRequirement, Long> {
    List<DocumentRequirement> findByApplicationTypeIdOrderByNameAsc(Long applicationTypeId);

    boolean existsByApplicationTypeIdAndName(Long applicationTypeId, String name);
}
