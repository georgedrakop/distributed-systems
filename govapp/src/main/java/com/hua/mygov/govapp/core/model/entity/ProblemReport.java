package com.hua.mygov.govapp.core.model.entity;

import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import jakarta.persistence.*;

@Entity
public class ProblemReport {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String  title;

    private String description;

    private  String  location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Problemstatus problemstatus;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @ManyToOne
    @JoinColumn(name="employee_id")
    private User employee;

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public Problemstatus getProblemstatus() {
        return problemstatus;
    }

    public void setProblemstatus(Problemstatus problemstatus) {
        this.problemstatus = problemstatus;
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

    public User getEmployee() {
        return employee;
    }

    public void setEmployee(User employee) {
        this.employee = employee;
    }
}
