package com.hua.mygov.govapp.core.service.dto;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import java.time.Instant;

/**
 * RequestView (DTO): ένα αίτημα όπως το βλέπει ο πολίτης που το υπέβαλε ή ο αρμόδιος υπάλληλος.
 * <p>
 * Δεν περιέχει idempotency key, hash περιεχομένου ή διαδρομές αρχείων στον δίσκο.
 *
 * @see com.hua.mygov.govapp.core.model.entity.Application
 */
public record RequestView(
        long id,
        String protocolNumber,
        Long applicationTypeId,
        String applicationTypeName,
        String departmentName,
        Applicationstatus status,
        String description,
        Instant submittedAt,
        Instant decidedAt,
        String decisionReason,
        boolean overdue
) {}
