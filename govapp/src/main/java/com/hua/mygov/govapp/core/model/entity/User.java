package com.hua.mygov.govapp.core.model.entity;

import com.hua.mygov.govapp.core.model.enums.EmailDeliveryStatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "users", uniqueConstraints = {
        @UniqueConstraint(name = "uq_users_username", columnNames = "username"),
        @UniqueConstraint(name = "uq_users_email", columnNames = "email")
})
public class User {
    @Column(nullable = false)
    private String username;

    @Column(nullable = false)
    private String password; // BCrypt hash

    @Column(nullable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ΠΑ-01: κάθε υπάλληλος ανήκει σε ακριβώς ένα τμήμα. Για πολίτη/admin είναι null.
    @ManyToOne
    @JoinColumn(name = "department_id")
    private Department department;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status = UserStatus.PENDING;

    // NFR-03: ο κωδικός επαλήθευσης αποθηκεύεται μόνο ως hash, λήγει σε 15', έως 5 προσπάθειες
    private String verificationCodeHash;
    private Instant verificationExpiresAt;
    private int verificationAttempts;

    // Ασύγχρονη αποστολή του κωδικού: QUEUED στη συναλλαγή της εγγραφής, μετά SENT/UNCERTAIN/NOT_SENT
    @Enumerated(EnumType.STRING)
    @Column(name = "email_delivery", length = 20)
    private EmailDeliveryStatus emailDelivery;
    private Instant emailDeliveryAt;

    private Instant createdAt;

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public Long getId() {
        return id;
    }
    // set  id   ειναι  τσαμπα  γιενται  απο  την  βαση  μεσω  του  ειδικου   annotation

    public Department getDepartment() {
        return department;
    }

    public void setDepartment(Department department) {
        this.department = department;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }

    public String getVerificationCodeHash() {
        return verificationCodeHash;
    }

    public void setVerificationCodeHash(String verificationCodeHash) {
        this.verificationCodeHash = verificationCodeHash;
    }

    public Instant getVerificationExpiresAt() {
        return verificationExpiresAt;
    }

    public void setVerificationExpiresAt(Instant verificationExpiresAt) {
        this.verificationExpiresAt = verificationExpiresAt;
    }

    public int getVerificationAttempts() {
        return verificationAttempts;
    }

    public void setVerificationAttempts(int verificationAttempts) {
        this.verificationAttempts = verificationAttempts;
    }

    public EmailDeliveryStatus getEmailDelivery() {
        return emailDelivery;
    }

    public void setEmailDelivery(EmailDeliveryStatus emailDelivery) {
        this.emailDelivery = emailDelivery;
    }

    public Instant getEmailDeliveryAt() {
        return emailDeliveryAt;
    }

    public void setEmailDeliveryAt(Instant emailDeliveryAt) {
        this.emailDeliveryAt = emailDeliveryAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
