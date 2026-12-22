package com.hua.mygov.govapp.config;

import com.hua.mygov.govapp.core.service.features.admin.live.AdminLiveSocket;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket {@code ws(s)://<host>/admin/live}.
 * <ul>
 *   <li>Είναι κάτω από το {@code /admin/**}: το handshake περνά από το Spring Security
 *       (ROLE_ADMIN, cookie συνεδρίας), όπως κάθε σελίδα διαχείρισης.</li>
 *   <li>Χωρίς {@code setAllowedOrigins}: δέχεται μόνο το ίδιο origin, άρα άλλο site δεν μπορεί
 *       να ανοίξει κανάλι με το cookie του admin.</li>
 * </ul>
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final AdminLiveSocket adminLiveSocket;

    public WebSocketConfig(AdminLiveSocket adminLiveSocket) {
        this.adminLiveSocket = adminLiveSocket;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(adminLiveSocket, "/admin/live");
    }
}
