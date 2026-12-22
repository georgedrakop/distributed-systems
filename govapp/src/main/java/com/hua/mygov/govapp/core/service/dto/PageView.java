package com.hua.mygov.govapp.core.service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Μία σελίδα αποτελεσμάτων (DTO) για το REST API.
 * <p>
 * Δικό μας σταθερό σχήμα JSON αντί για το {@link Page} της Spring, του οποίου η σειριοποίηση δεν είναι
 * εγγυημένα σταθερή ανάμεσα σε εκδόσεις.
 *
 * @param content       οι εγγραφές της σελίδας
 * @param page          αριθμός σελίδας (από 0)
 * @param size          μέγιστες εγγραφές ανά σελίδα
 * @param totalElements σύνολο εγγραφών σε όλες τις σελίδες
 * @param totalPages    σύνολο σελίδων
 */
@Schema(description = "Σελίδα αποτελεσμάτων, ταξινομημένη κατά id")
public record PageView<T>(
        @Schema(description = "Οι εγγραφές της σελίδας")
        List<T> content,
        @Schema(description = "Αριθμός σελίδας, από 0", example = "0")
        int page,
        @Schema(description = "Εγγραφές ανά σελίδα (1–100)", example = "20")
        int size,
        @Schema(description = "Συνολικό πλήθος εγγραφών", example = "57")
        long totalElements,
        @Schema(description = "Συνολικό πλήθος σελίδων", example = "3")
        int totalPages
) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    /**
     * Έλεγχος παραμέτρων και Pageable με σταθερή ταξινόμηση κατά id, ώστε μια εγγραφή να μην εμφανίζεται
     * σε δύο σελίδες ή να χάνεται όταν μπαίνουν νέες εγγραφές στο τέλος.
     *
     * @throws IllegalArgumentException για page &lt; 0 ή size εκτός [1, MAX_SIZE] (400 στο REST API)
     */
    public static Pageable request(final int page, final int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Η παράμετρος page πρέπει να είναι 0 ή μεγαλύτερη");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("Η παράμετρος size πρέπει να είναι από 1 έως " + MAX_SIZE);
        }
        return PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id"));
    }

    public static <E, T> PageView<T> of(final Page<E> page, final Function<E, T> mapper) {
        return new PageView<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
