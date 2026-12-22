package com.example.backend.accounting.connector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AccountingUrlPolicyTest {

    private final AccountingUrlPolicy production = new AccountingUrlPolicy(false);

    @Test
    void onlyAPublicHttpsAddressIsAccepted() {
        assertThat(production.check("https://93.184.216.34/")).isEqualTo("https://93.184.216.34");
        for (String refused :
                new String[] {
                    "http://93.184.216.34",
                    "https://127.0.0.1",
                    "https://10.0.0.5",
                    "https://192.168.1.20",
                    "https://169.254.169.254",
                    "https://localhost",
                    "https://93.184.216.34/odoo?db=x",
                    "ftp://93.184.216.34",
                    "pas une adresse"
                }) {
            assertThatThrownBy(() -> production.check(refused))
                    .as(refused)
                    .isInstanceOf(AccountingRejection.class)
                    .hasMessageContaining("Adresse du logiciel refusée");
        }
    }

    @Test
    void aLocalFakeIsOnlyAllowedWhenAskedFor() {
        AccountingUrlPolicy tests = new AccountingUrlPolicy(true);
        assertThat(tests.check("http://127.0.0.1:8097/")).isEqualTo("http://127.0.0.1:8097");
        assertThatThrownBy(() -> production.check("http://127.0.0.1:8097"))
                .isInstanceOf(AccountingRejection.class);
    }

    @Test
    void readsTheMajorVersion() {
        assertThat(OdooConnector.major("19.0")).isEqualTo(19);
        assertThat(OdooConnector.major("saas~18.3")).isEqualTo(18);
        assertThat(OdooConnector.major("17.0+e")).isEqualTo(17);
        assertThat(OdooConnector.major(null)).isZero();
    }
}
