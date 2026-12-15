package com.hua.mygov.govapp.integration.mapper;

import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import com.hua.mygov.govapp.integration.exception.RemoteContractException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Mapper to convert the MITOS response (JSON του GET /v1/services/{id}) to {@link ProcedureDTO}.
 * <p>
 * Χωρίζει τη ΜΕΤΑΦΡΑΣΗ δεδομένων από την ΕΠΙΚΟΙΝΩΝΙΑ: ο {@code MitosAdapter} κάνει το HTTP (timeouts, retry, cache)
 * και ο mapper μετατρέπει το JSON του MITOS στο DTO της εφαρμογής. Αν το MITOS αλλάξει τη μορφή του, αλλάζει μόνο εδώ.
 * <p>
 * Ανεκτική ανάγνωση: άγνωστα πεδία αγνοούνται και όσα προαιρετικά λείπουν γίνονται {@code null} ή κενή λίστα.
 * Αν λείπει το {@code data}, το {@code id} ή ο τίτλος, η απάντηση δεν τηρεί το συμβόλαιο: {@link RemoteContractException}.
 * <pre>
 * data.id, data.uuid                          → id, uuid
 * data.title.el / data.title.en               → titleEl / titleEn
 * data.metadata.process.description           → description
 * data.metadata.process.deadline_duration     → deadlineDuration (ISO-8601, π.χ. "P10D")
 * data.metadata.glance.evidences.value        → evidencesSummary (π.χ. "Δεν απαιτούνται")
 * data.metadata.process_evidences[]           → evidences (type, description)
 * </pre>
 */
@Component
public class MitosProcedureMapper {

    @SuppressWarnings("unchecked")
    public ProcedureDTO convertResponseToProcedureDTO(final String code, final Map<String, Object> body) {
        if (body == null) {
            throw new RemoteContractException("Κενή απάντηση από το MITOS για " + code, null);
        }
        final Object dataObj = body.get("data");
        if (!(dataObj instanceof Map)) {
            throw new RemoteContractException("Λείπει το πεδίο data από την απάντηση του MITOS.", null);
        }
        final Map<String, Object> data = (Map<String, Object>) dataObj;

        final String id = str(data.get("id"));
        final Map<String, Object> title = map(data.get("title"));
        final String titleEl = str(title.get("el"));
        final String titleEn = str(title.get("en"));
        if (id == null || (titleEl == null && titleEn == null)) {
            throw new RemoteContractException("Η απάντηση του MITOS δεν έχει id ή τίτλο.", null);
        }

        final Map<String, Object> metadata = map(data.get("metadata"));
        final Map<String, Object> process = map(metadata.get("process"));
        final Map<String, Object> glance = map(metadata.get("glance"));
        final Map<String, Object> glanceEvidences = map(glance.get("evidences"));

        return new ProcedureDTO(
                id,
                str(data.get("uuid")),
                titleEl,
                titleEn,
                str(process.get("description")),
                str(process.get("deadline_duration")),
                glanceEvidences.get("value") instanceof String s ? s : null,
                evidences(metadata.get("process_evidences")));
    }

    private static List<ProcedureDTO.Evidence> evidences(final Object evidencesObj) {
        final List<ProcedureDTO.Evidence> evidences = new ArrayList<>();
        if (evidencesObj instanceof List<?> list) {
            for (final Object item : list) {
                final Map<String, Object> ev = map(item);
                final String type = str(ev.get("process_evidence_type"));
                final String description = str(ev.get("process_evidence_description"));
                if (type != null || description != null) {
                    evidences.add(new ProcedureDTO.Evidence(type, description));
                }
            }
        }
        return List.copyOf(evidences);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(final Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    private static String str(final Object o) {
        if (o == null) {
            return null;
        }
        final String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }
}
