package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.enums.Appointmentstatus;
import com.hua.mygov.govapp.core.model.entity.Application;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import java.util.List;
import java.util.Optional;

@Repository
public interface ApplicationRepository
extends JpaRepository<Application, Long>{
    //  βρισκουμε αιτησεις  που  ανηκουν σε  user
    List<Application> findByUserId(Long userId);

    // με  βαση  τον  αριθμο προτοκωλου
    Optional<Application> findByProtocolnumber(String protocolnumber);

    // ελεγχος  για  αν  υπαρχει αριθμο προτοκωλου
    boolean existsByProtocolnumber(String protocolnumber);

    // παιρνουμε  το status
    List<Application> findByStatus(Appointmentstatus status);

    // παιρνουμε  το application type
    List<Application> findByApplicationtypeId(Long applicationTypeId);

    List<Application> findByStatus(Applicationstatus status);
}
