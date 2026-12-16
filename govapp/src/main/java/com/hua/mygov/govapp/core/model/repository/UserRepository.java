package com.hua.mygov.govapp.core.model.repository;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    /**
     * SELECT ... FOR UPDATE: επαλήθευση και επαναποστολή κωδικού σειριοποιούνται ανά χρήστη, ώστε ο
     * μετρητής προσπαθειών να μην ξεπερνά το όριο και να μην ισχύουν δύο κωδικοί ταυτόχρονα.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmailForUpdate(@Param("email") String email);

    /** Integration API: χρήστες μιας κατάστασης ανά σελίδα, με το τμήμα στο ίδιο SELECT (όχι N+1). */
    @EntityGraph(attributePaths = "department")
    Page<User> findByStatus(UserStatus status, Pageable pageable);

    // Για σύνδεση με username ή email (UC-02)
    Optional<User> findByUsernameOrEmail(String username, String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.email = :email")
    Optional<User> findByEmailForUpdate(@Param("email") String email);
}
