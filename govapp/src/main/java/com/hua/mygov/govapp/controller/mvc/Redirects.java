package com.hua.mygov.govapp.controller.mvc;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URI;

/**
 * Βοηθός για το Post/Redirect/Get: μετά από ένα POST επιστρέφουμε στη σελίδα που υπέβαλε τη φόρμα.
 * Κρατάμε μόνο path και query του Referer, ώστε να μη γίνεται ποτέ redirect σε άλλο site.
 */
public final class Redirects {

    private Redirects() {
    }

    /** @return "redirect:/..." προς τη σελίδα του Referer, αλλιώς προς το fallback */
    public static String back(final HttpServletRequest request, final String fallback) {
        return "redirect:" + backPath(request, fallback);
    }

    public static String backPath(final HttpServletRequest request, final String fallback) {
        final String referer = request.getHeader("Referer");
        if (referer == null || referer.isBlank()) return fallback;
        try {
            final URI uri = URI.create(referer);
            final String path = uri.getRawPath();
            if (path == null || !path.startsWith("/") || path.startsWith("//")) return fallback;
            final String contextPath = request.getContextPath();
            final String local = (!contextPath.isEmpty() && path.startsWith(contextPath))
                    ? path.substring(contextPath.length()) : path;
            if (local.isEmpty() || local.startsWith("/login")) return fallback;
            return uri.getRawQuery() == null ? local : local + "?" + uri.getRawQuery();
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
