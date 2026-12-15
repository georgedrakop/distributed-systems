/**
 * DTOs (Data Transfer Objects) που επιστρέφει το REST API ως JSON.
 * <p>
 * Είναι {@code record}, χωρίς λογική, και περιέχουν ΜΟΝΟ τα πεδία που επιτρέπεται να βγουν προς τα έξω: όχι κωδικούς,
 * hash, email, idempotency keys ή διαδρομές αρχείων. Τα φτιάχνουν οι mappers του
 * {@code com.hua.mygov.govapp.core.service.mapper} από τα entities.
 * <p>
 * Διαφέρουν από το {@code core.service.model}, που κρατά τα εσωτερικά μοντέλα των services (εντολές, αποτελέσματα με
 * entities, το ανεβασμένο αρχείο, events) και δεν βγαίνει ποτέ αυτούσιο από το API.
 */
package com.hua.mygov.govapp.core.service.dto;
