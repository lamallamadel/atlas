package com.example.backend.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.PartiePrenanteRepository;
import com.example.backend.repository.ReferentialRepository;
import com.example.backend.repository.WorkflowDefinitionRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Agences ORG-001 / ORG-002 : sans leur fiche, parrainage et informations répondaient 404. */
class SeedDataLoaderOrganizationsTest {

    private final OrganizationRepository organizations = mock(OrganizationRepository.class);
    private final AnnonceRepository annonces = mock(AnnonceRepository.class);

    private final SeedDataLoader loader =
            new SeedDataLoader(
                    annonces,
                    mock(DossierRepository.class),
                    mock(PartiePrenanteRepository.class),
                    mock(ReferentialRepository.class),
                    mock(WorkflowDefinitionRepository.class),
                    organizations);

    @Test
    void aDatabaseAlreadySeededStillGetsItsTwoAgencies() {
        when(annonces.count()).thenReturn(4L);
        when(organizations.findByOrgId(any())).thenReturn(Optional.empty());

        loader.run();

        ArgumentCaptor<OrganizationEntity> saved =
                ArgumentCaptor.forClass(OrganizationEntity.class);
        verify(organizations, times(2)).save(saved.capture());
        assertThat(saved.getAllValues())
                .extracting(OrganizationEntity::getOrgId, OrganizationEntity::getOrgType)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("ORG-001", "AGENCY"),
                        org.assertj.core.groups.Tuple.tuple("ORG-002", "AGENCY"));
    }

    @Test
    void existingAgenciesAreLeftUntouched() {
        when(annonces.count()).thenReturn(4L);
        when(organizations.findByOrgId(any())).thenReturn(Optional.of(new OrganizationEntity()));

        loader.run();

        verify(organizations, never()).save(any());
    }
}
