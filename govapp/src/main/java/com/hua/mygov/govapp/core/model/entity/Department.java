package com.hua.mygov.govapp.core.model.entity;
import jakarta.persistence.*;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uq_department_name", columnNames = "name"))
public class Department {
    @Column(nullable = false)
    private String name;
    private String description;// συντομα  αρμοδιοτητες
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long  id;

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

    public Long getId() {
        return id;
    }
    // set  id   ειναι  τσαμπα  γιενται  απο  την  βαση  μεσω  του  ειδικου   annotation
}
