package com.hua.mygov.govapp.core.service.features.request.helpers;

import com.hua.mygov.govapp.core.service.model.FileUpload;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * A2 idempotency: hash του περιεχομένου μιας υποβολής (τύπος, περιγραφή, δικαιολογητικά), ώστε ίδιο
 * Idempotency-Key με άλλο payload να απορρίπτεται (T24). Καθαρή συνάρτηση, χωρίς εξαρτήσεις.
 */
public final class PayloadHashes {

    private PayloadHashes() {
    }

    /** A2: hash του περιεχομένου, ώστε ίδιο key με άλλο payload να απορρίπτεται (T24). */
    public static String hashPayload(Long typeId, String description, List<FileUpload> files) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(String.valueOf(typeId).getBytes(StandardCharsets.UTF_8));
            md.update((byte) 0);
            md.update(String.valueOf(description).getBytes(StandardCharsets.UTF_8));
            for (FileUpload f : files) {
                md.update((byte) 0);
                md.update(String.valueOf(f.documentType()).getBytes(StandardCharsets.UTF_8));
                md.update((byte) 0);
                md.update(MessageDigest.getInstance("SHA-256").digest(f.content() == null ? new byte[0] : f.content()));
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
