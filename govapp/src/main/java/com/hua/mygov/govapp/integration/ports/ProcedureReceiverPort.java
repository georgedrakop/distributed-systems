package com.hua.mygov.govapp.integration.ports;

import com.hua.mygov.govapp.integration.dto.ProcedureDTO;

public interface ProcedureReceiverPort {
    ProcedureDTO ProcedureRequirments(String procedureCode);
}
