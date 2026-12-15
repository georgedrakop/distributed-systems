package com.hua.mygov.govapp.integration.mapper;

import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import com.hua.mygov.govapp.integration.exception.RemoteContractException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** JSON του MITOS → {@link ProcedureDTO}, χωρίς δίκτυο: σωστά πεδία, ανεκτική ανάγνωση, σφάλμα συμβολαίου. */
class MitosProcedureMapperTest {

    MitosProcedureMapper mapper = new MitosProcedureMapper();

    @Test
    void fullResponse_isMappedToAllFields() {
        Map<String, Object> body = Map.of("data", Map.of(
                "id", "123456",
                "uuid", "0f8c2a1e-1111-2222-3333-444455556666",
                "title", Map.of("el", "Πιστοποιητικό εγγυτέρων συγγενών", "en", "Certificate of next of kin"),
                "metadata", Map.of(
                        "process", Map.of("description", "Έκδοση πιστοποιητικού", "deadline_duration", "P10D"),
                        "glance", Map.of("evidences", Map.of("value", "Απαιτούνται")),
                        "process_evidences", List.of(
                                Map.of("process_evidence_type", "Ταυτότητα",
                                        "process_evidence_description", "Αστυνομική ταυτότητα"),
                                Map.of("process_evidence_type", "Εξουσιοδότηση")))));

        ProcedureDTO dto = mapper.convertResponseToProcedureDTO("123456", body);

        assertThat(dto.id()).isEqualTo("123456");
        assertThat(dto.uuid()).isEqualTo("0f8c2a1e-1111-2222-3333-444455556666");
        assertThat(dto.titleEl()).isEqualTo("Πιστοποιητικό εγγυτέρων συγγενών");
        assertThat(dto.titleEn()).isEqualTo("Certificate of next of kin");
        assertThat(dto.description()).isEqualTo("Έκδοση πιστοποιητικού");
        assertThat(dto.deadlineDuration()).isEqualTo("P10D");
        assertThat(dto.evidencesSummary()).isEqualTo("Απαιτούνται");
        assertThat(dto.evidences()).containsExactly(
                new ProcedureDTO.Evidence("Ταυτότητα", "Αστυνομική ταυτότητα"),
                new ProcedureDTO.Evidence("Εξουσιοδότηση", null));
    }

    @Test
    void minimalResponse_optionalFieldsAreNull_andUnknownFieldsIgnored() {
        Map<String, Object> body = Map.of(
                "data", Map.of("id", "123456", "title", Map.of("en", "Only English"), "unknown", "αγνοείται"),
                "meta", Map.of("version", 2));

        ProcedureDTO dto = mapper.convertResponseToProcedureDTO("123456", body);

        assertThat(dto.titleEl()).isNull();
        assertThat(dto.titleEn()).isEqualTo("Only English");
        assertThat(dto.description()).isNull();
        assertThat(dto.deadlineDuration()).isNull();
        assertThat(dto.evidencesSummary()).isNull();
        assertThat(dto.evidences()).isEmpty();
    }

    @Test
    void blankValues_becomeNull_andEmptyEvidencesAreSkipped() {
        Map<String, Object> body = Map.of("data", Map.of(
                "id", "123456",
                "title", Map.of("el", "Τίτλος"),
                "metadata", Map.of(
                        "process", Map.of("description", "   "),
                        "process_evidences", List.of(Map.of(), Map.of("process_evidence_type", " ")))));

        ProcedureDTO dto = mapper.convertResponseToProcedureDTO("123456", body);

        assertThat(dto.description()).isNull();
        assertThat(dto.evidences()).isEmpty();
    }

    @Test
    void contractViolations_throwRemoteContractException() {
        assertThatThrownBy(() -> mapper.convertResponseToProcedureDTO("123456", null))
                .isInstanceOf(RemoteContractException.class);
        assertThatThrownBy(() -> mapper.convertResponseToProcedureDTO("123456", Map.of("items", List.of())))
                .isInstanceOf(RemoteContractException.class);                     // λείπει το data
        assertThatThrownBy(() -> mapper.convertResponseToProcedureDTO("123456",
                Map.of("data", Map.of("title", Map.of("el", "Χωρίς id")))))
                .isInstanceOf(RemoteContractException.class);                     // λείπει το id
        assertThatThrownBy(() -> mapper.convertResponseToProcedureDTO("123456",
                Map.of("data", Map.of("id", "123456", "title", Map.of()))))
                .isInstanceOf(RemoteContractException.class);                     // λείπει ο τίτλος
    }
}
