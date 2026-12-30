package com.example.backend.listingimport;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.entity.enums.AnnonceType;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ListingImportValuesTest {

    @Test
    void pricesWrittenTheMoroccanOrTheEnglishWayAreRead() {
        assertThat(ListingImportValues.number("1 250 000 DH")).isEqualByComparingTo("1250000");
        assertThat(ListingImportValues.number("1.250.000")).isEqualByComparingTo("1250000");
        assertThat(ListingImportValues.number("1,250,000")).isEqualByComparingTo("1250000");
        assertThat(ListingImportValues.number("1 250 000,50 MAD"))
                .isEqualByComparingTo("1250000.50");
        assertThat(ListingImportValues.number("1.250.000,50")).isEqualByComparingTo("1250000.50");
        assertThat(ListingImportValues.number("8500.5")).isEqualByComparingTo("8500.5");
        assertThat(ListingImportValues.number("120 m²")).isEqualByComparingTo("120");
        assertThat(ListingImportValues.number("12,5")).isEqualByComparingTo(new BigDecimal("12.5"));
        assertThat(ListingImportValues.number("à négocier")).isNull();
        assertThat(ListingImportValues.number("-5")).isNull();
    }

    @Test
    void transactionAndPropertyTypesAreRecognised() {
        assertThat(ListingImportValues.type("Vente")).isEqualTo(AnnonceType.SALE);
        assertThat(ListingImportValues.type("À vendre")).isEqualTo(AnnonceType.SALE);
        assertThat(ListingImportValues.type("location")).isEqualTo(AnnonceType.RENT);
        assertThat(ListingImportValues.type("A louer")).isEqualTo(AnnonceType.RENT);
        assertThat(ListingImportValues.type("Viager")).isNull();

        assertThat(ListingImportValues.category("Appartement")).isEqualTo("APARTMENT");
        assertThat(ListingImportValues.category("Villa avec piscine")).isEqualTo("HOUSE");
        assertThat(ListingImportValues.category("Local commercial")).isEqualTo("COMMERCIAL");
        assertThat(ListingImportValues.category("Terrain")).isNull();

        assertThat(ListingImportValues.currency(null)).isEqualTo("MAD");
        assertThat(ListingImportValues.currency("DH")).isEqualTo("MAD");
        assertThat(ListingImportValues.currency("€")).isEqualTo("EUR");
        assertThat(ListingImportValues.currency("XYZ")).isNull();
    }

    @Test
    void headersAreMatchedToFieldsWithoutAccentsOrCase() {
        assertThat(ListingImportField.suggest("Titre")).isEqualTo(ListingImportField.TITLE);
        assertThat(ListingImportField.suggest("Superficie (m²)"))
                .isEqualTo(ListingImportField.SURFACE);
        assertThat(ListingImportField.suggest("Tél. propriétaire"))
                .isEqualTo(ListingImportField.OWNER_PHONE);
        assertThat(ListingImportField.suggest("E-mail")).isEqualTo(ListingImportField.OWNER_EMAIL);
        assertThat(ListingImportField.suggest("Prix de vente")).isEqualTo(ListingImportField.PRICE);
        assertThat(ListingImportField.suggest("Référence interne")).isNull();
    }

    @Test
    void frenchExcelCsvWithSemicolonsAndWindows1252IsRead() {
        byte[] bytes =
                "Titre;Ville;Prix\nAppartement Gauthier;Casablanca;\"1 250 000\"\n"
                        .getBytes(Charset.forName("windows-1252"));
        ImportTable table = ImportFileReader.read("annonces.csv", bytes);
        assertThat(table.headers()).containsExactly("Titre", "Ville", "Prix");
        assertThat(table.rows().get(0))
                .containsExactly("Appartement Gauthier", "Casablanca", "1 250 000");
        assertThat(table.firstDataRow()).isEqualTo(2);

        byte[] withAccents =
                "Titre;Ville\nRésidence Anfa;Casablanca\n"
                        .getBytes(Charset.forName("windows-1252"));
        assertThat(ImportFileReader.read("a.csv", withAccents).rows().get(0).get(0))
                .isEqualTo("Résidence Anfa");

        byte[] utf8Bom =
                ("﻿Titre,Ville\nRésidence Anfa,Casablanca\n").getBytes(StandardCharsets.UTF_8);
        ImportTable bom = ImportFileReader.read("a.csv", utf8Bom);
        assertThat(bom.headers()).containsExactly("Titre", "Ville");
        assertThat(bom.rows().get(0).get(0)).isEqualTo("Résidence Anfa");
    }

    @Test
    void aFirstNameColumnMakesNomTheFamilyName() {
        List<String> both = List.of("Prénom", "Nom", "Téléphone");
        assertThat(LeadImportField.suggest("Nom", both)).isEqualTo(LeadImportField.LAST_NAME);
        assertThat(ContactImportField.suggest("Nom", both)).isEqualTo(ContactImportField.LAST_NAME);
        assertThat(LeadImportField.suggest("Nom complet", both)).isEqualTo(LeadImportField.NAME);
        List<String> alone = List.of("Nom", "Téléphone");
        assertThat(LeadImportField.suggest("Nom", alone)).isEqualTo(LeadImportField.NAME);
        assertThat(ContactImportField.suggest("Nom", alone)).isEqualTo(ContactImportField.NAME);
    }

    @Test
    void aFirstNameGivenApartIsNeverLost() {
        assertThat(ListingImportValues.fullName(null, "Amal", "Tazi")).isEqualTo("Amal Tazi");
        assertThat(ListingImportValues.fullName("Tazi", "Amal", null)).isEqualTo("Amal Tazi");
        assertThat(ListingImportValues.fullName("Amal Tazi", "Amal", null)).isEqualTo("Amal Tazi");
        assertThat(ListingImportValues.fullName("Alami", "Al", null)).isEqualTo("Al Alami");
        assertThat(ListingImportValues.fullName(null, null, null)).isNull();
    }
}
