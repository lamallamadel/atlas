package com.example.backend.service;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Optional;

/**
 * Cibles permises pour un webhook sortant (lot T4) : le serveur appelle une URL choisie par une
 * agence, elle ne doit pas viser son propre réseau (boucle locale, réseau privé, adresses de lien
 * local dont les métadonnées du cloud, multidiffusion, CGNAT, IPv6 unique-local).
 *
 * <p>Contrôlée à la création (refus 400) et à chaque envoi (un nom peut se mettre à pointer
 * ailleurs entre-temps). À la création, un nom qu'on ne sait pas résoudre est accepté ; à l'envoi,
 * il est refusé.
 */
public final class WebhookTargets {

    /** Code repris dans le message d'erreur d'une livraison refusée. */
    public static final String REFUSED = "WEBHOOK_TARGET_REFUSED";

    private WebhookTargets() {}

    /** Raison du refus, ou vide si l'URL est permise. */
    public static Optional<String> refusal(String url, boolean requireResolvable) {
        URI uri;
        try {
            uri = URI.create(url == null ? "" : url.trim());
        } catch (IllegalArgumentException e) {
            return Optional.of("URL illisible");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) {
            return Optional.of("seuls http et https sont permis");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return Optional.of("hôte manquant");
        }
        String bare = host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
        if (bare.equalsIgnoreCase("localhost")
                || bare.toLowerCase(Locale.ROOT).endsWith(".localhost")) {
            return Optional.of("adresse interne");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(bare);
        } catch (UnknownHostException e) {
            return requireResolvable ? Optional.of("hôte introuvable") : Optional.empty();
        }
        for (InetAddress address : addresses) {
            if (isInternal(address)) {
                return Optional.of("adresse interne");
            }
        }
        return Optional.empty();
    }

    /** Refuse (400) une URL qui vise le réseau interne. */
    public static void requireAllowed(String url) {
        refusal(url, false)
                .ifPresent(
                        reason -> {
                            throw new IllegalArgumentException(
                                    REFUSED + " : URL de webhook refusée (" + reason + ")");
                        });
    }

    static boolean isInternal(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] b = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = b[0] & 0xff;
            int second = b[1] & 0xff;
            return first == 0 // « ce réseau »
                    || (first == 100 && second >= 64 && second <= 127) // CGNAT
                    || (first == 192 && second == 0 && (b[2] & 0xff) == 0); // IETF
        }
        if (address instanceof Inet6Address) {
            return (b[0] & 0xfe) == 0xfc; // fc00::/7 unique-local
        }
        return false;
    }
}
