package com.hua.mygov.govapp.core.model.entity;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import jakarta.persistence.*;

@Entity
public class Application {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String description;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Applicationstatus status;

    @Column(unique = true, nullable = false)
    private String protocolnumber;

    @ManyToOne
    @JoinColumn(name = "application_type_id", nullable = false)
    private ApplicationType applicationtype;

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
}
