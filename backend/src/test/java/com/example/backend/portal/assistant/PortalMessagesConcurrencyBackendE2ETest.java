package com.example.backend.portal.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainClientService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Messages de l'assistant du portail, plusieurs visiteurs à la fois (SF-33, lot 7) : l'appel au
 * modèle ne garde aucun verrou. Écritures réelles, effacées à la fin : un verrou ne se voit
 * qu'entre deux transactions.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PortalMessagesConcurrencyBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-PORTAL-TURNS";
    private static final int RESERVE = 5;

    @Autowired private PortalMessages api;
    @Autowired private JdbcTemplate jdbc;

    private final BrainClientService model = mock(BrainClientService.class);
    private PortalMessages target;
    private Object realBrain;
    private Object realAssistant;
    private Object realReserve;

    @BeforeEach
    void commonPortalWithAi() {
        target = AopTestUtils.getUltimateTargetObject(api);
        realBrain = ReflectionTestUtils.getField(target, "brain");
        realAssistant = ReflectionTestUtils.getField(target, "assistant");
        realReserve = ReflectionTestUtils.getField(target, "reserve");
        PortalAssistantService assistant = mock(PortalAssistantService.class);
        when(assistant.scope(anyString())).thenReturn(ORG);
        when(assistant.config(anyString()))
                .thenReturn(
                        new PortalAssistantService.AssistantConfig(
                                true, "ATLAS", true, null, null, List.of("fr", "ar")));
        ReflectionTestUtils.setField(target, "brain", model);
        ReflectionTestUtils.setField(target, "assistant", assistant);
        ReflectionTestUtils.setField(target, "reserve", RESERVE);
        clean();
        jdbc.update(
                "insert into portal_assistant_settings(id,enabled,daily_cap,monthly_budget) values(1,true,100,10)");
    }

    @AfterEach
    void restore() {
        ReflectionTestUtils.setField(target, "brain", realBrain);
        ReflectionTestUtils.setField(target, "assistant", realAssistant);
        ReflectionTestUtils.setField(target, "reserve", realReserve);
        clean();
    }

    private void clean() {
        jdbc.update("delete from portal_conversation where org_id=?", ORG);
        jdbc.update("delete from portal_ai_spend");
        jdbc.update("delete from portal_assistant_settings");
    }

    private String conversation(int messages) {
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "insert into portal_conversation(id,org_id,mode,language,lines,message_count,expires_at) values(?,?,'ATLAS','fr','',?,?)",
                id,
                ORG,
                messages,
                Timestamp.from(Instant.now().plusSeconds(3600)));
        return id;
    }

    private PortalMessages.Reply ask(String conversation) {
        return api.message(
                new PortalMessages.Request(conversation, null, null, "fr", "Quel est le prix ?"),
                new MockHttpServletRequest());
    }

    private int count(String conversation) {
        return jdbc.queryForObject(
                "select message_count from portal_conversation where id=?",
                Integer.class,
                conversation);
    }

    private long reserved() {
        return jdbc.queryForObject(
                "select coalesce(sum(reserved_centimes),0) from portal_ai_spend", Long.class);
    }

    private <R> List<R> together(List<Callable<R>> calls) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(calls.size())) {
            List<Future<R>> running = new ArrayList<>();
            for (Callable<R> call : calls) {
                running.add(pool.submit(call));
            }
            List<R> out = new ArrayList<>();
            for (Future<R> f : running) {
                out.add(f.get(30, TimeUnit.SECONDS));
            }
            return out;
        }
    }

    @Test
    void twoVisitorsAreAnsweredAtTheSameTime() throws Exception {
        // Chaque appel au modèle attend l'autre : si le premier bloque le second, rien ne répond.
        CyclicBarrier both = new CyclicBarrier(2);
        when(model.agentText(any(), anyMap()))
                .thenAnswer(
                        i -> {
                            both.await(4, TimeUnit.SECONDS);
                            return Optional.of("prix");
                        });
        String first = conversation(0);
        String second = conversation(0);

        List<PortalMessages.Reply> replies = together(List.of(() -> ask(first), () -> ask(second)));

        assertThat(replies).extracting(PortalMessages.Reply::topic).containsOnly("prix");
        assertThat(replies).extracting(PortalMessages.Reply::remaining).containsOnly(29);
        assertThat(count(first)).isEqualTo(1);
        assertThat(count(second)).isEqualTo(1);
        assertThat(reserved()).isEqualTo(2L * RESERVE);
    }

    @Test
    void theThirtiethMessageIsTakenOnce() throws Exception {
        when(model.agentText(any(), anyMap())).thenReturn(Optional.of("prix"));
        String id = conversation(29);
        Callable<Integer> one =
                () -> {
                    try {
                        ask(id);
                        return 200;
                    } catch (ResponseStatusException e) {
                        return e.getStatusCode().value();
                    }
                };

        assertThat(together(List.of(one, one))).containsExactlyInAnyOrder(200, 429);
        assertThat(count(id)).isEqualTo(30);
        assertThat(reserved()).isEqualTo(RESERVE);
    }

    @Test
    void aSilentModelGivesTheMessageBackButKeepsTheReservedBudget() {
        when(model.agentText(any(), anyMap())).thenReturn(Optional.empty());
        String id = conversation(3);

        assertThatThrownBy(() -> ask(id)).hasMessageContaining("LLM_UNAVAILABLE");

        assertThat(count(id)).isEqualTo(3);
        assertThat(reserved()).isEqualTo(RESERVE);
    }

    @Test
    void beyondTheLimitOfCallsTheVisitorIsGuidedAndNothingIsReserved() {
        Semaphore calls = (Semaphore) ReflectionTestUtils.getField(target, "calls");
        int free = calls.drainPermits();
        String id = conversation(3);
        try {
            assertThatThrownBy(() -> ask(id)).hasMessageContaining("LLM_UNAVAILABLE");
        } finally {
            calls.release(free);
        }
        assertThat(count(id)).isEqualTo(3);
        assertThat(reserved()).isZero();
    }
}
