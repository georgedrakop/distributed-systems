package com.hua.mygov.govapp.core.service.features.admin.live;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.service.features.admin.StatisticsService;
import com.hua.mygov.govapp.core.service.model.ServiceResults.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Το κανάλι WebSocket, με ψεύτικα sessions (χωρίς server): ποιος γίνεται δεκτός και τι στέλνεται.
 * Οι αποστολές γίνονται σε δικό τους thread, γι' αυτό οι έλεγχοι περιμένουν με timeout().
 */
class AdminLiveSocketTest {

    StatisticsService statistics = mock(StatisticsService.class);
    TrafficTotals traffic = new TrafficTotals();
    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    AdminLiveSocket socket = new AdminLiveSocket(statistics, traffic, json);

    Statistics stats = new Statistics(Map.of(Applicationstatus.PENDING, 2L), List.of(), null, 0, Map.of());

    @BeforeEach
    void setUp() {
        when(statistics.computeStatistics()).thenReturn(stats);
    }

    @AfterEach
    void tearDown() {
        socket.close();
    }

    @Test
    void admin_receivesFullSnapshot_onConnect() throws Exception {
        WebSocketSession admin = session("s1", "ROLE_ADMIN");

        socket.afterConnectionEstablished(admin);

        ArgumentCaptor<TextMessage> sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(admin, timeout(2000).times(2)).sendMessage(sent.capture());
        assertThat(sent.getAllValues().get(0).getPayload()).contains("\"type\":\"stats\"").contains("\"PENDING\":2");
        assertThat(sent.getAllValues().get(1).getPayload()).contains("\"type\":\"traffic\"").contains("\"visitors\":0");
    }

    @Test
    void nonAdmin_isRejected() throws Exception {
        WebSocketSession citizen = session("s2", "ROLE_CITIZEN");

        socket.afterConnectionEstablished(citizen);

        verify(citizen).close(CloseStatus.POLICY_VIOLATION);
        verify(citizen, after(300).never()).sendMessage(any());
    }

    @Test
    void statsChanged_isSentToConnectedAdmins() throws Exception {
        WebSocketSession admin = session("s3", "ROLE_ADMIN");
        socket.afterConnectionEstablished(admin);
        verify(admin, timeout(2000).times(2)).sendMessage(any());   // η αρχική εικόνα

        socket.statsChanged();

        verify(admin, timeout(2000).times(3)).sendMessage(any());
    }

    @Test
    void withoutConnectedAdmins_nothingIsComputed() {
        socket.statsChanged();
        socket.trafficChanged();

        verify(statistics, after(300).never()).computeStatistics();
    }

    private static WebSocketSession session(String id, String authority) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        when(session.getPrincipal()).thenReturn(UsernamePasswordAuthenticationToken.authenticated(
                "user-" + id, null, List.of(new SimpleGrantedAuthority(authority))));
        return session;
    }
}
