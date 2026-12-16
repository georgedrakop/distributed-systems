package com.hua.mygov.govapp.core.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Objects;

/**
 * Client entity: εξωτερικό σύστημα (integration client) που καλεί το REST API με δικό του token.
 * <p>
 * Ίδιο σχήμα με το εργαστήριο (DS-Lab-OfficeHours, Client). Το secret αποθηκεύεται ως BCrypt hash,
 * ποτέ σε καθαρό κείμενο. Οι ρόλοι είναι CSV χωρίς το πρόθεμα ROLE_ (π.χ. "INTEGRATION_READ").
 */
@Entity
@Table(
        name = "client",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_client_name", columnNames = "name")
        }
)
public class Client {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    @NotNull
    @NotBlank
    @Size(max = 100)
    @Pattern(regexp = "^[a-zA-Z][a-zA-Z0-9_]*$")
    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @NotNull
    @NotBlank
    @Size(max = 255)
    @Column(name = "secret", nullable = false, length = 255)
    private String secret;

    @NotNull
    @NotBlank
    @Pattern(regexp = "^(?!.*\\bROLE_)[A-Z]+_[A-Z]+(?:,[A-Z]+_[A-Z]+)*$")
    @Column(name = "roles_csv", nullable = false, length = 255)
    private String rolesCsv;

    public Client(Long id, String name, String secret, String rolesCsv) {
        this.id = id;
        this.name = name;
        this.secret = secret;
        this.rolesCsv = rolesCsv;
    }

    public Client() {
    }

    public Long getId() {
        return this.id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return this.name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSecret() {
        return this.secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public String getRolesCsv() {
        return this.rolesCsv;
    }

    public void setRolesCsv(String rolesCsv) {
        this.rolesCsv = rolesCsv;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        Client client = (Client) o;
        return Objects.equals(this.name, client.name)
                && Objects.equals(this.secret, client.secret)
                && Objects.equals(this.rolesCsv, client.rolesCsv);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.name, this.secret, this.rolesCsv);
    }

    @Override
    public String toString() {
        return "Client[id=" + this.id + "]"; // ποτέ το secret στα logs
    }
}
