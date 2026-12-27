package com.example.backend.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** SF-25, D-CPT-12 : qui est « comptable seul », et ce qu'il ouvre. */
class AccountantScopeTest {

    private static Authentication as(String... authorities) {
        return new UsernamePasswordAuthenticationToken(
                "u", "n/a", Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void onlyAnAccountantWithoutOtherRoleIsConfined() {
        assertThat(AccountantScope.isAccountantOnly(as("ROLE_ACCOUNTANT"))).isTrue();
        assertThat(AccountantScope.isAccountantOnly(as("ROLE_ACCOUNTANT", "ROLE_ADMIN"))).isFalse();
        assertThat(AccountantScope.isAccountantOnly(as("ROLE_ACCOUNTANT", "ROLE_PRO"))).isFalse();
        assertThat(AccountantScope.isAccountantOnly(as("ROLE_ADMIN"))).isFalse();
        assertThat(AccountantScope.isAccountantOnly(null)).isFalse();
    }

    @Test
    void opensItsAccountAndTheAccountingOnly() {
        assertThat(AccountantScope.allows("/api/v1/me")).isTrue();
        assertThat(AccountantScope.allows("/api/v1/me/photo")).isTrue();
        assertThat(AccountantScope.allows("/api/v1/billing/status")).isTrue();
        assertThat(AccountantScope.allows("/api/v1/features")).isTrue();
        assertThat(AccountantScope.allows("/api/v1/user/preferences/display")).isTrue();
        assertThat(AccountantScope.allows("/api/v1/accounting/review")).isTrue();
        assertThat(AccountantScope.allows("/api/v1/fee-requests/4/validate")).isTrue();
        assertThat(AccountantScope.allows("/api/v1/dossiers/12/fee-requests")).isTrue();
        // Ses alertes seulement : le tri se fait dans NotificationService.
        assertThat(AccountantScope.allows("/api/v1/notifications/unread-count")).isTrue();
        assertThat(AccountantScope.allows("/api/v1/ping")).isTrue();

        assertThat(AccountantScope.allows("/api/v1/dossiers/12")).isFalse();
        assertThat(AccountantScope.allows("/api/v1/dossiers/12/notes")).isFalse();
        assertThat(AccountantScope.allows("/api/v1/dossiers/12/fee-requests-x")).isFalse();
        assertThat(AccountantScope.allows("/api/v1/mentions")).isFalse();
        assertThat(AccountantScope.allows("/api/v1/billing/invoices")).isFalse();
        assertThat(AccountantScope.allows("/api/v1/notifications-x")).isFalse();
        assertThat(AccountantScope.allows(null)).isFalse();
    }
}
