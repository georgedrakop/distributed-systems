package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.Document;
import com.hua.mygov.govapp.core.model.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DocumentRepository extends JpaRepository<Document, Long> {
    List<Document> findByUser(User user);

    List<Document> findByUserId(Long userId);

    List<Document> findByDocumentName(String documentName);

    List<Document> findByApplicationId(Long applicationId);

    List<Document> findByApplicationIdOrderByUploadDateAsc(Long applicationId);
}
