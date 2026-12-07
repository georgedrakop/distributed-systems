package com.hua.mygov.govapp.core.model.entity;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import jakarta.persistence.*;

import java.time.Instant;

/**
 * ERD: STATUS_HISTORY. Κάθε μεταβολή αιτήματος γράφεται εδώ στην ίδια συναλλαγή (NFR-08, TX-1/2/5).
 */
@Entity
@Table(name = "status_history")
public class StatusHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Enumerated(EnumType.STRING)
    private Applicationstatus fromStatus; // null στην υποβολή

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Applicationstatus toStatus;

    @ManyToOne
    @JoinColumn(name = "changed_by", nullable = false)
    private User changedBy;

    @Column(length = 2000)
    private String reason;

    @Column(nullable = false)
    private Instant changedAt;

    public Long getId() {
        return id;
    }

    public Application getApplication() {
        return application;
    }

    public void setApplication(Application application) {
        this.application = application;
    }

    public Applicationstatus getFromStatus() {
        return fromStatus;
    }

    public void setFromStatus(Applicationstatus fromStatus) {
        this.fromStatus = fromStatus;
    }

    public Applicationstatus getToStatus() {
        return toStatus;
    }

    public void setToStatus(Applicationstatus toStatus) {
        this.toStatus = toStatus;
    }

    public User getChangedBy() {
        return changedBy;
    }

    public void setChangedBy(User changedBy) {
        this.changedBy = changedBy;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public void setChangedAt(Instant changedAt) {
        this.changedAt = changedAt;
    }
}
