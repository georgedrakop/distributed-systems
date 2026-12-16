package com.hua.mygov.govapp.core.service.dto;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import java.time.Instant;

/**
 * General view of {@link com.hua.mygov.govapp.core.model.entity.Application} entity.
 * <p>
 * Δεν περιέχει την ελεύθερη περιγραφή του πολίτη, το idempotency key ή το hash του payload.
 *
 * @see com.hua.mygov.govapp.core.model.entity.Application
 */
public record ApplicationView(
        long id,
        String protocolNumber,
        Long applicationTypeId,
        String applicationTypeName,
        String departmentName,
        Applicationstatus status,
        Instant submittedAt,
        boolean overdue,
        UserView citizen,
        UserView assignedEmployee
) {}
