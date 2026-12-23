package com.example.backend.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.springframework.security.web.firewall.FirewalledRequest;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.StrictHttpFirewall;
import org.springframework.stereotype.Component;

/**
 * N'accepte que des adresses sous leur forme canonique (RFC 3986, § 6.2.2.2) ; les autres reçoivent
 * 400. Les accents et les espaces encodés restent acceptés.
 */
@Component
public class PlainPathFirewall extends StrictHttpFirewall {

    private static final Pattern ENCODED_PLAIN_CHARACTER =
            Pattern.compile(
                    "%(?:2[dD]|3[0-9]|4[1-9a-fA-F]|5[0-9aAfF]|6[1-9a-fA-F]|7[0-9aA])");

    @Override
    public FirewalledRequest getFirewalledRequest(HttpServletRequest request)
            throws RequestRejectedException {
        String uri = request.getRequestURI();
        if (uri != null && ENCODED_PLAIN_CHARACTER.matcher(uri).find()) {
            throw new RequestRejectedException("Adresse non canonique.");
        }
        return super.getFirewalledRequest(request);
    }
}
