package com.hua.mygov.govapp.core.model.entity;

import jakarta.persistence.*;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uq_application_type_name", columnNames = "name"))
public class ApplicationType {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    private String description;

    @ManyToOne
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    // Κωδικός διαδικασίας στο MITOS (6ψήφιος ή uuid). Null = ο τύπος δεν συνδέεται με MITOS.
    private String mitosId;

    // Προθεσμία διεκπεραίωσης σε ημέρες (BR-06, UC-17)
    @Column(nullable = false)
    private int deadlineDays = 30;

    // UC-13: απενεργοποίηση αντί διαγραφής
    @Column(nullable = false)
    private boolean active = true;

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Department getDepartment() {
        return department;
    }

    public void setDepartment(Department department) {
        this.department = department;
    }

    public String getMitosId() {
        return mitosId;
    }

    public void setMitosId(String mitosId) {
        this.mitosId = mitosId;
    }

    public int getDeadlineDays() {
        return deadlineDays;
    }

    public void setDeadlineDays(int deadlineDays) {
        this.deadlineDays = deadlineDays;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
