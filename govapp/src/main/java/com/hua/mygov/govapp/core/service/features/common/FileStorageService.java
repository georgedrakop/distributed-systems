package com.hua.mygov.govapp.core.service.features.common;

import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Αρχεία δικαιολογητικών και φωτογραφιών σε τοπικό δίσκο/volume (ΠΑ-05). Στη βάση κρατείται μόνο η
 * σχετική διαδρομή.
 * <p>
 * Τα αρχεία ΔΕΝ συμμετέχουν στη συναλλαγή της βάσης (ενότητα 7.5). Γι' αυτό:
 * <ol>
 *   <li>{@link #storeTemp} γράφει σε προσωρινή θέση πριν τη συναλλαγή,</li>
 *   <li>{@link #promote} τα μετακινεί στην τελική θέση μετά το commit,</li>
 *   <li>{@link #discard} τα σβήνει αν η συναλλαγή γίνει rollback.</li>
 * </ol>
 * Αν η εφαρμογή πέσει ανάμεσα στο commit και στο promote, μένει εγγραφή χωρίς αρχείο· το
 * καταγράφουμε στα logs (γνωστό όριο, ενότητα 7.5). Με την επέκταση A4 (MinIO) αλλάζει μόνο αυτή η κλάση.
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    public static final long MAX_BYTES = 5L * 1024 * 1024; // 5 MB
    public static final Set<String> DOCUMENT_TYPES = Set.of("application/pdf", "image/jpeg", "image/png");
    public static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png");

    private static final Map<String, String> EXTENSIONS = Map.of(
            "application/pdf", ".pdf",
            "image/jpeg", ".jpg",
            "image/png", ".png");

    private final Path root;

    /** Αρχείο που γράφτηκε προσωρινά και περιμένει commit. */
    public record StoredFile(Path tempPath, String finalRelativePath, String originalFilename,
                             String contentType, long size, String documentType) {
    }

    public FileStorageService(@Value("${FILE_STORAGE_DIR:./uploads}") String rootDir) {
        this.root = Path.of(rootDir).toAbsolutePath().normalize();
    }

    /** Έλεγχος τύπου (και από τα πρώτα bytes, όχι μόνο από το Content-Type του client) και μεγέθους -> 400. */
    public void validate(FileUpload file, Set<String> allowedTypes) {
        if (file == null || file.content() == null || file.size() == 0) {
            throw new BusinessRuleException("Το αρχείο είναι κενό.");
        }
        if (file.size() > MAX_BYTES) {
            throw new BusinessRuleException("Το αρχείο " + safeName(file.originalFilename())
                    + " υπερβαίνει το όριο των 5 MB.");
        }
        String type = normalizeType(file.contentType());
        if (!allowedTypes.contains(type) || !matchesSignature(type, file.content())) {
            throw new BusinessRuleException("Μη αποδεκτός τύπος αρχείου: " + safeName(file.originalFilename())
                    + ". Επιτρέπονται: " + String.join(", ", allowedTypes) + ".");
        }
    }

    public StoredFile storeTemp(FileUpload file, String folder) {
        String type = normalizeType(file.contentType());
        String name = UUID.randomUUID() + EXTENSIONS.getOrDefault(type, "");
        try {
            Path tmpDir = Files.createDirectories(root.resolve("tmp"));
            Path temp = tmpDir.resolve(name);
            Files.write(temp, file.content());
            return new StoredFile(temp, folder + "/" + name, safeName(file.originalFilename()), type,
                    file.size(), file.documentType());
        } catch (IOException e) {
            throw new UncheckedIOException("Αποτυχία αποθήκευσης αρχείου", e);
        }
    }

    /** Μετά το commit. */
    public void promote(StoredFile file) {
        Path target = resolveInsideRoot(file.finalRelativePath());
        try {
            Files.createDirectories(target.getParent());
            try {
                Files.move(file.tempPath(), target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(file.tempPath(), target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            // Η εγγραφή στη βάση υπάρχει ήδη· το καταγράφουμε για reconciliation.
            log.error("Committed εγγραφή χωρίς αρχείο: {} (temp {})", file.finalRelativePath(), file.tempPath(), e);
        }
    }

    public void promoteAll(Collection<StoredFile> files) {
        files.forEach(this::promote);
    }

    /** Σε rollback. */
    public void discard(Collection<StoredFile> files) {
        for (StoredFile f : files) {
            try {
                Files.deleteIfExists(f.tempPath());
            } catch (IOException e) {
                log.warn("Δεν σβήστηκε το προσωρινό αρχείο {}", f.tempPath(), e);
            }
        }
    }

    /** Διαδρομή για λήψη. Ο έλεγχος πρόσβασης γίνεται από τον καλούντα. */
    public Path resolveExisting(String relativePath) {
        Path p = resolveInsideRoot(relativePath);
        if (!Files.isRegularFile(p)) {
            throw new NotFoundException("Το αρχείο δεν βρέθηκε.");
        }
        return p;
    }

    private Path resolveInsideRoot(String relativePath) {
        Path p = root.resolve(relativePath).normalize();
        if (!p.startsWith(root)) { // προστασία από path traversal
            throw new NotFoundException("Το αρχείο δεν βρέθηκε.");
        }
        return p;
    }

    private static String normalizeType(String contentType) {
        if (contentType == null) {
            return "";
        }
        String t = contentType.toLowerCase(Locale.ROOT).trim();
        int semicolon = t.indexOf(';');
        return semicolon >= 0 ? t.substring(0, semicolon).trim() : t;
    }

    private static boolean matchesSignature(String type, byte[] c) {
        return switch (type) {
            case "application/pdf" -> c.length >= 4 && c[0] == '%' && c[1] == 'P' && c[2] == 'D' && c[3] == 'F';
            case "image/png" -> c.length >= 8 && (c[0] & 0xFF) == 0x89 && c[1] == 'P' && c[2] == 'N' && c[3] == 'G';
            case "image/jpeg" -> c.length >= 3 && (c[0] & 0xFF) == 0xFF && (c[1] & 0xFF) == 0xD8 && (c[2] & 0xFF) == 0xFF;
            default -> false;
        };
    }

    private static String safeName(String name) {
        if (name == null || name.isBlank()) {
            return "αρχείο";
        }
        String base = Path.of(name).getFileName().toString();
        return base.length() > 200 ? base.substring(0, 200) : base;
    }
}
