package com.hua.mygov.govapp.core.model.entity;

import jakarta.persistence.*;

/**
 * ERD: DOCUMENT_REQUIREMENT. Δικαιολογητικά που ορίζει ο Admin για κάθε τύπο αιτήματος (ΠΑ-04, UC-13).
 * Το Document.documentType πρέπει να ταιριάζει με το name μιας απαίτησης.
 */
@Entity
@Table(name = "document_requirement", uniqueConstraints =
        @UniqueConstraint(name = "uq_requirement_type_name", columnNames = {"application_type_id", "name"}))
public class DocumentRequirement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "application_type_id", nullable = false)
    private ApplicationType applicationType;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private boolean mandatory = true;

    @Column(length = 2000)
    private String instructions;

    public Long getId() {
        return id;
    }

    public ApplicationType getApplicationType() {
        return applicationType;
    }

    public void setApplicationType(ApplicationType applicationType) {
        this.applicationType = applicationType;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isMandatory() {
        return mandatory;
    }

    public void setMandatory(boolean mandatory) {
        this.mandatory = mandatory;
    }

    public String getInstructions() {
        return instructions;
    }

    public void setInstructions(String instructions) {
        this.instructions = instructions;
    }
}
