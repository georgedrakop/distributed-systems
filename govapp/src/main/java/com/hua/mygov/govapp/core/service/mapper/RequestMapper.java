package com.hua.mygov.govapp.core.service.mapper;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Document;
import com.hua.mygov.govapp.core.model.entity.StatusHistory;
import com.hua.mygov.govapp.core.service.dto.RequestDetailsView;
import com.hua.mygov.govapp.core.service.dto.RequestDetailsView.DocumentView;
import com.hua.mygov.govapp.core.service.dto.RequestDetailsView.HistoryEntryView;
import com.hua.mygov.govapp.core.service.dto.RequestView;
import com.hua.mygov.govapp.core.service.model.ServiceResults.CitizenApplicationView;
import com.hua.mygov.govapp.core.service.model.ServiceResults.StaffApplicationView;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Mapper to convert {@link Application} (και τα αποτελέσματα του RequestService) σε DTOs του REST API.
 */
@Component
public class RequestMapper {

    public RequestView convertApplicationToRequestView(final Application application) {
        if (application == null) {
            return null;
        }
        final ApplicationType type = application.getApplicationtype();
        return new RequestView(
                application.getId(),
                application.getProtocolnumber(),
                type == null ? null : type.getId(),
                type == null ? null : type.getName(),
                type == null || type.getDepartment() == null ? null : type.getDepartment().getName(),
                application.getStatus(),
                application.getDescription(),
                application.getSubmittedAt(),
                application.getDecidedAt(),
                application.getDecisionReason(),
                application.isOverdue()
        );
    }

    public RequestDetailsView convertCitizenViewToRequestDetailsView(final CitizenApplicationView view) {
        if (view == null) {
            return null;
        }
        return details(view.application(), view.currentDocuments(), view.history());
    }

    public RequestDetailsView convertStaffViewToRequestDetailsView(final StaffApplicationView view) {
        if (view == null) {
            return null;
        }
        return details(view.application(), view.currentDocuments(), view.history());
    }

    private RequestDetailsView details(final Application application,
                                       final List<Document> documents,
                                       final List<StatusHistory> history) {
        return new RequestDetailsView(
                this.convertApplicationToRequestView(application),
                documents == null ? List.of() : documents.stream().map(RequestMapper::document).toList(),
                history == null ? List.of() : history.stream().map(RequestMapper::historyEntry).toList()
        );
    }

    private static DocumentView document(final Document d) {
        return new DocumentView(d.getId(), d.getDocumentType(), d.getDocumentName(), d.getContentType(),
                d.getSizeBytes(), d.getUploadDate());
    }

    private static HistoryEntryView historyEntry(final StatusHistory h) {
        return new HistoryEntryView(
                h.getFromStatus(),
                h.getToStatus(),
                h.getChangedBy() == null || h.getChangedBy().getRole() == null ? null : h.getChangedBy().getRole().name(),
                h.getReason(),
                h.getChangedAt());
    }
}
