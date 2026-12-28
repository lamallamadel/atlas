package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityNotFoundException;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

class LocalFileStorageStrategyTest {

    @TempDir Path root;

    private Path base;
    private LocalFileStorageStrategy storage;

    @BeforeEach
    void setUp() throws Exception {
        base = Files.createDirectories(root.resolve("storage"));
        storage = new LocalFileStorageStrategy();
        ReflectionTestUtils.setField(storage, "basePath", base.toString());
    }

    @Test
    void storesAndReadsBackUnderTheBaseFolder() throws Exception {
        String path =
                storage.storeInFolder("ORG-1", "dossiers/7", "plan.pdf", bytes("contenu"), 7, null);

        assertThat(path).startsWith("ORG-1/dossiers/7/").endsWith("_plan.pdf");
        assertThat(storage.exists(path)).isTrue();
        try (InputStream in = storage.retrieve(path)) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("contenu");
        }
        storage.delete(path);
        assertThat(storage.exists(path)).isFalse();
    }

    @Test
    void aMissingFileIsNotFoundAndItsPathIsNotTold() {
        assertThatThrownBy(() -> storage.retrieve("ORG-1/annonces/7/media/perdu.jpg"))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Fichier introuvable");
    }

    @Test
    void refusesAFolderThatLeavesTheBase() throws Exception {
        assertThatThrownBy(
                        () ->
                                storage.storeInFolder(
                                        "ORG-1", "../../evil", "x.txt", bytes("x"), 1, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(root.resolve("evil"))).isFalse();
    }

    @Test
    void refusesToReadDeleteOrProbeOutsideTheBase() throws Exception {
        Path outside = Files.writeString(root.resolve("secret.txt"), "secret");

        assertThatThrownBy(() -> storage.retrieve("../secret.txt"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete("../secret.txt"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.exists(outside.toString()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(outside)).isTrue();
    }

    @Test
    void fileNameCannotCarryASeparator() {
        String path =
                storage.storeInFolder("ORG-1", "docs", "../../a/b.txt", bytes("x"), 1, null);

        assertThat(path).startsWith("ORG-1/docs/").endsWith("_.._.._a_b.txt");
        assertThat(path.substring("ORG-1/docs/".length())).doesNotContain("/");
        assertThat(base.resolve(path).normalize()).startsWith(base);
    }

    private static InputStream bytes(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }
}
