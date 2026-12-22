package com.example.backend.assistant;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Pièces jointes d'une question à Atlas IA (étape 5b) : PDF ou photos, 3 au plus, 10 Mo en tout (5
 * Mo par photo, limite du modèle). Le type vient du contenu, jamais du nom ni de ce que le
 * navigateur annonce. Les fichiers ne sont pas gardés : seuls nom, type et taille restent avec la
 * question.
 */
final class AssistantAttachments {

    static final int MAX_FILES = 3;
    static final long MAX_TOTAL_BYTES = 10L * 1024 * 1024;
    static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;

    /** Pièce jointe envoyée par l'écran : nom et contenu en base64. */
    record Incoming(String name, String data) {}

    /** Pièce jointe vérifiée ; {@code data} en base64, tel qu'envoyé au modèle. */
    record Checked(String name, String mediaType, long size, String data) {
        String kind() {
            return "application/pdf".equals(mediaType) ? "PDF" : "PHOTO";
        }
    }

    /** Ce qui reste d'une pièce jointe avec la question. */
    record Kept(String name, String kind, long size) {}

    private AssistantAttachments() {}

    static List<Checked> check(List<Incoming> files) {
        if (files == null || files.isEmpty()) {
            return List.of();
        }
        if (files.size() > MAX_FILES) {
            throw refuse(HttpStatus.BAD_REQUEST, "ATTACHMENT_TOO_MANY");
        }
        List<Checked> out = new ArrayList<>();
        long total = 0;
        for (Incoming f : files) {
            byte[] bytes;
            try {
                bytes = Base64.getDecoder().decode(f.data() == null ? "" : f.data().strip());
            } catch (IllegalArgumentException e) {
                throw refuse(HttpStatus.BAD_REQUEST, "ATTACHMENT_UNREADABLE");
            }
            if (bytes.length == 0) {
                throw refuse(HttpStatus.BAD_REQUEST, "ATTACHMENT_UNREADABLE");
            }
            String type = mediaTypeOf(bytes);
            if (type == null) {
                throw refuse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "ATTACHMENT_TYPE");
            }
            total += bytes.length;
            if (total > MAX_TOTAL_BYTES
                    || (!"application/pdf".equals(type) && bytes.length > MAX_PHOTO_BYTES)) {
                throw refuse(HttpStatus.PAYLOAD_TOO_LARGE, "ATTACHMENT_TOO_LARGE");
            }
            out.add(
                    new Checked(
                            cleanName(f.name(), type),
                            type,
                            bytes.length,
                            Base64.getEncoder().encodeToString(bytes)));
        }
        return out;
    }

    /** Ligne gardée en base : {@code type|taille|nom}, une par pièce jointe. */
    static String keep(List<Checked> files) {
        if (files.isEmpty()) {
            return null;
        }
        StringBuilder b = new StringBuilder();
        for (Checked c : files) {
            String line = c.kind() + "|" + c.size() + "|" + c.name();
            if (b.length() + line.length() + 1 > 2000) {
                break;
            }
            if (!b.isEmpty()) {
                b.append('\n');
            }
            b.append(line);
        }
        return b.toString();
    }

    static List<Kept> read(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        List<Kept> out = new ArrayList<>();
        for (String line : stored.split("\n")) {
            String[] p = line.split("\\|", 3);
            if (p.length == 3) {
                long size;
                try {
                    size = Long.parseLong(p[1]);
                } catch (NumberFormatException e) {
                    size = 0;
                }
                out.add(new Kept(p[2], p[0], size));
            }
        }
        return out;
    }

    /** PDF, JPEG, PNG ou WebP d'après les premiers octets ; {@code null} sinon. */
    static String mediaTypeOf(byte[] b) {
        if (starts(b, 0x25, 0x50, 0x44, 0x46, 0x2D)) {
            return "application/pdf";
        }
        if (starts(b, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (starts(b, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        if (b.length >= 12
                && starts(b, 0x52, 0x49, 0x46, 0x46)
                && b[8] == 'W'
                && b[9] == 'E'
                && b[10] == 'B'
                && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static boolean starts(byte[] b, int... sig) {
        if (b.length < sig.length) {
            return false;
        }
        for (int i = 0; i < sig.length; i++) {
            if ((b[i] & 0xFF) != sig[i]) {
                return false;
            }
        }
        return true;
    }

    /** Nom affiché : sans chemin ni caractère de contrôle, 120 caractères au plus. */
    static String cleanName(String raw, String type) {
        String n = raw == null ? "" : raw;
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1);
        n = n.replaceAll("[\\p{Cntrl}|]", " ").strip();
        if (n.length() > 120) {
            n = n.substring(0, 119) + "…";
        }
        if (n.isEmpty()) {
            n = "application/pdf".equals(type) ? "document.pdf" : "photo";
        }
        return n;
    }

    private static ResponseStatusException refuse(HttpStatus status, String code) {
        return new ResponseStatusException(status, code);
    }
}
