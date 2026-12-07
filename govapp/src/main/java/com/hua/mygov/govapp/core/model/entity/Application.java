package com.hua.mygov.govapp.core.model.entity;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(uniqueConstraints = {
        // BR-01: η μοναδικότητα του πρωτοκόλλου επιβάλλεται από τη βάση (το όνομα το ελέγχει το RequestService)
        @UniqueConstraint(name = Application.UQ_PROTOCOL, columnNames = "protocolnumber"),
        // A2: idempotency key
        @UniqueConstraint(name = Application.UQ_IDEMPOTENCY, columnNames = "idempotency_key")
})
public class Application {
    public static final String UQ_PROTOCOL = "uq_application_protocol";
    public static final String UQ_IDEMPOTENCY = "uq_application_idempotency";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 2000)
    private String description;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Applicationstatus status;

    @Column(nullable = false)
    private String protocolnumber;

    @ManyToOne
    @JoinColumn(name = "application_type_id", nullable = false)
    private ApplicationType applicationtype;

    // UC-09: ανατεθειμένος υπάλληλος (προαιρετικός)
    @ManyToOne
    @JoinColumn(name = "assigned_employee_id")
    private User assignedEmployee;

    @Column(nullable = false)
    private Instant submittedAt;

    private Instant decidedAt;

    @Column(length = 2000)
    private String decisionReason;

    // UC-17 / BR-06
    @Column(nullable = false)
    private boolean overdue;

    // A2: idempotency key και hash του περιεχομένου
    @Column(name = "idempotency_key")
    private String idempotencyKey;

    private String payloadHash;

    public Long getId() {
        return id;
    }
    //setters   γινονται  ganerated   στην  βαση

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Applicationstatus getStatus() {
        return status;
    }

    public void setStatus(Applicationstatus status) {
        this.status = status;
    }

    public String getProtocolnumber() {
        return protocolnumber;
    }

    public void setProtocolnumber(String protocolnumber) {
        this.protocolnumber = protocolnumber;
    }

    public ApplicationType getApplicationtype() {
        return applicationtype;
    }

    public void setApplicationtype(ApplicationType applicationtype) {
        this.applicationtype = applicationtype;
    }

    public User getAssignedEmployee() {
        return assignedEmployee;
    }

    public void setAssignedEmployee(User assignedEmployee) {
        this.assignedEmployee = assignedEmployee;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public String getDecisionReason() {
        return decisionReason;
    }

    public void setDecisionReason(String decisionReason) {
        this.decisionReason = decisionReason;
    }

    public boolean isOverdue() {
        return overdue;
    }

    public void setOverdue(boolean overdue) {
        this.overdue = overdue;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public void setPayloadHash(String payloadHash) {
        this.payloadHash = payloadHash;
    }
}
