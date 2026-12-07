package com.hua.mygov.govapp.core.model.entity;

import com.hua.mygov.govapp.core.model.enums.Appointmentstatus;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * BR-04: η μη επικάλυψη επιβάλλεται από το exclusion constraint "appointment_no_overlap"
 * (src/main/resources/schema.sql), όχι μόνο από έλεγχο στον κώδικα.
 */
@Entity
public class Appointment {
    public static final String NO_OVERLAP_CONSTRAINT = "appointment_no_overlap";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private LocalDate date;
    @Column(nullable = false)
    private LocalTime startTime;
    @Column(nullable = false)
    private LocalTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Appointmentstatus status;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    // Προαιρετική σύνδεση με αίτημα του ίδιου πολίτη (UC-07 βήμα 2)
    @ManyToOne
    @JoinColumn(name = "application_id")
    private Application application;

    private String cancelReason;

    public Long getId() {
        return id;
    }
    // το set   γινεται   genarated   απο  την  βαση

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalTime startTime) {
        this.startTime = startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalTime endTime) {
        this.endTime = endTime;
    }

    public Appointmentstatus getStatus() {
        return status;
    }

    public void setStatus(Appointmentstatus status) {
        this.status = status;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Department getDepartment() {
        return department;
    }

    public void setDepartment(Department department) {
        this.department = department;
    }

    public Application getApplication() {
        return application;
    }

    public void setApplication(Application application) {
        this.application = application;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public void setCancelReason(String cancelReason) {
        this.cancelReason = cancelReason;
    }
}
