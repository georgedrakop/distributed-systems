package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.Comment;
import com.hua.mygov.govapp.core.model.enums.CommentVisibility;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CommentRepository extends JpaRepository<Comment, Long> {

    List<Comment> findByApplicationId(Long applicationId);

    List<Comment> findByApplicationIdOrderByCreatedAtAsc(Long applicationId);

    // UC-06 / T18: ο πολίτης βλέπει μόνο τα δημόσια
    List<Comment> findByApplicationIdAndVisibilityOrderByCreatedAtAsc(Long applicationId, CommentVisibility visibility);

    List<Comment> findByEmployeeId(Long employeeId);
}
