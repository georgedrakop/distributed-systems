package com.hua.mygov.govapp.controller.mvc.error;

import jakarta.servlet.http.Part;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;

import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Α2/Α4: μήνυμα αντί για σκέτο 403 όταν το αρχείο είναι πολύ μεγάλο ή έληξε η συνεδρία.
 * Χωρίς Spring context: το request/response είναι mock.
 */
class UiAccessDeniedHandlerTest {

    static final String FLASH_MAPS = SessionFlashMapManager.class.getName() + ".FLASH_MAPS";

    UiAccessDeniedHandler handler = new UiAccessDeniedHandler();

    @Test
    void oversizedUpload_redirectsBackToForm_withSizeMessage() throws Exception {
        MockHttpServletRequest request = new OversizedMultipartRequest();
        request.getSession(true);
        request.addHeader("Referer", "http://localhost:8080/requests/new?typeId=3");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(request, response, invalidToken());

        assertThat(response.getRedirectedUrl()).isEqualTo("/requests/new?typeId=3");
        FlashMap flash = savedFlash(request);
        assertThat(flash.get("errorMessage")).isEqualTo(UiAccessDeniedHandler.TOO_LARGE_MESSAGE);
        assertThat(flash.getTargetRequestPath()).isEqualTo("/requests/new");
    }

    @Test
    void expiredSession_redirectsToLogin() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/appointments");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(request, response, new MissingCsrfTokenException("abc"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login?expired");
        assertThat(response.getStatus()).isEqualTo(302);
    }

    @Test
    void staleTokenWithLiveSession_redirectsBack_withResendMessage() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/reports");
        request.getSession(true);
        request.addHeader("Referer", "http://localhost:8080/reports/new");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(request, response, invalidToken());

        assertThat(response.getRedirectedUrl()).isEqualTo("/reports/new");
        assertThat(savedFlash(request).get("errorMessage")).isEqualTo(UiAccessDeniedHandler.STALE_FORM_MESSAGE);
    }

    @Test
    void refererFromOtherSite_neverRedirectsOutside() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/reports");
        request.getSession(true);
        request.addHeader("Referer", "//evil.example/steal");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(request, response, invalidToken());

        // Κρατιέται μόνο το path: το redirect μένει μέσα στην εφαρμογή (το πολύ 404), ποτέ σε άλλο host
        assertThat(response.getRedirectedUrl()).isEqualTo("/steal");
    }

    @Test
    void otherAccessDenied_keepsPlain403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(request, response, new AccessDeniedException("όχι admin"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    void normalMultipart_isNotOversized() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/requests");
        request.setContentType("multipart/form-data; boundary=x");
        assertThat(UiAccessDeniedHandler.isOversizedMultipart(request)).isFalse();

        MockHttpServletRequest plain = new MockHttpServletRequest("POST", "/requests");
        plain.setContentType("application/x-www-form-urlencoded");
        assertThat(UiAccessDeniedHandler.isOversizedMultipart(plain)).isFalse();
    }

    // ---------- helpers

    private static InvalidCsrfTokenException invalidToken() {
        return new InvalidCsrfTokenException(new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "expected"), null);
    }

    @SuppressWarnings("unchecked")
    private static FlashMap savedFlash(MockHttpServletRequest request) {
        List<FlashMap> maps = (List<FlashMap>) request.getSession().getAttribute(FLASH_MAPS);
        assertThat(maps).hasSize(1);
        return maps.get(0);
    }

    /** Όπως ο Tomcat όταν ένα αρχείο ξεπερνά το max-file-size: το getParts() πετά IllegalStateException. */
    static class OversizedMultipartRequest extends MockHttpServletRequest {
        OversizedMultipartRequest() {
            super("POST", "/requests");
            setContentType("multipart/form-data; boundary=x");
        }

        @Override
        public Collection<Part> getParts() {
            throw new IllegalStateException("FileSizeLimitExceededException: field files exceeds its maximum");
        }
    }
}
