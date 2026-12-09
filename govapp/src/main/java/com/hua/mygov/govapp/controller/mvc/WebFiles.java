package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DocumentFile;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Μετατροπές αρχείων ανάμεσα στο web layer και στα services:
 * MultipartFile → FileUpload (τα services δεν εξαρτώνται από το Spring MVC) και DocumentFile → απάντηση λήψης.
 */
final class WebFiles {

    private WebFiles() {
    }

    /** @return null αν ο χρήστης δεν επέλεξε αρχείο */
    static FileUpload toUpload(final MultipartFile file, final String documentType) {
        if (file == null || file.isEmpty()) return null;
        try {
            return new FileUpload(file.getOriginalFilename(), file.getContentType(), file.getSize(),
                    file.getBytes(), documentType);
        } catch (IOException e) {
            throw new BusinessRuleException("Δεν ήταν δυνατή η ανάγνωση του αρχείου «" + file.getOriginalFilename() + "».");
        }
    }

    /**
     * Απάντηση λήψης/προβολής αρχείου. Το όνομα κωδικοποιείται σε UTF-8 (RFC 5987),
     * ώστε να μη χαλάνε τα ελληνικά ονόματα αρχείων.
     */
    static ResponseEntity<Resource> download(final DocumentFile file, final String filename, final String contentType) {
        final Resource resource = new FileSystemResource(file.path());
        final String name = filename != null && !filename.isBlank() ? filename : file.path().getFileName().toString();
        final MediaType mediaType = contentType != null && !contentType.isBlank()
                ? MediaType.parseMediaType(contentType)
                : MediaTypeFactory.getMediaType(name).orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(name, StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(resource);
    }
}
