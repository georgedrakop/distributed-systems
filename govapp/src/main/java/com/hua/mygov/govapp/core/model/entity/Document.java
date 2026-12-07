package com.hua.mygov.govapp.core.model.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;//  ΓΙΑ   ΚΥΚΛΟ  ΖΩΗΣ  ΕΓΓΡΑΦΟΥ

/**
 * Δικαιολογητικό. Κύκλος ζωής (Σχήμα 3): δεν διαγράφεται ποτέ· νέο έγγραφο ίδιου
 * documentType αντικαθιστά το παλιό και «ισχύει το νεότερο» (uploadDate).
 */
@Entity
public class Document {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private  String  documentName;
    private  String  documentType;
    private  LocalDateTime  uploadDate;
    private  String  filePath;// Αποθηκεύει τη διαδρομή του αρχείου στον server ο employee
    private  String  contentType;
    private  long    sizeBytes;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @ManyToOne
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    public Long getId() {
        return id;
    }
    //το   set   γινεται  απο  την  βαση  ειναι  gerated
    public String getDocumentName() {
        return documentName;
    }

    public void setDocumentName(String documentName) {
        this.documentName = documentName;
    }

    public String getDocumentType() {
        return documentType;
    }

    public void setDocumentType(String documentType) {
        this.documentType = documentType;
    }

    public LocalDateTime getUploadDate() {
        return uploadDate;
    }

    public void setUploadDate(LocalDateTime uploadDate) {
        this.uploadDate = uploadDate;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }
    public Application getApplication() {
        return application;
    }

    public void setApplication(Application application) {
        this.application = application;
    }
}
