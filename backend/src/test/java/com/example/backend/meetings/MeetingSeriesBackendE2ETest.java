package com.example.backend.meetings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

/** Réunion qui se répète chaque semaine (SF-32, EX-MTG-018). */
class MeetingSeriesBackendE2ETest extends MeetingTestBase {

    private static final LocalDateTime TEN = OpenSlot.in(3, 10);

    private Map<String, Object> body(LocalDateTime start, Integer weeks) {
        Map<String, Object> in = new HashMap<>();
        in.put("title", "Point du lundi");
        in.put("startTime", iso(start));
        in.put("endTime", iso(start.plusHours(1)));
        in.put("participants", List.of(SALMA.id(), NADIA.id()));
        in.put("agenda", List.of(Map.of("title", "Chiffres")));
        in.put("weeks", weeks);
        return in;
    }

    private ResultActions plan(LocalDateTime start, Integer weeks) throws Exception {
        return call(
                OMAR,
                post("/api/v1/meetings")
                        .content(objectMapper.writeValueAsString(body(start, weeks))));
    }

    private JsonNode upcoming() throws Exception {
        return json(call(SALMA, get("/api/v1/meetings?size=50"))).path("content");
    }

    private long count() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM meeting WHERE org_id = ?", Long.class, ORG);
    }

    @Test
    void twelveWeeksAtTheSameHourAndASingleNotificationEach() throws Exception {
        JsonNode first = json(plan(TEN, 12).andExpect(status().isCreated()));

        JsonNode all = upcoming();
        assertThat(all).hasSize(12);
        assertThat(all.findValuesAsText("startTime"))
                .containsExactlyElementsOf(
                        IntStream.range(0, 12).mapToObj(i -> iso(TEN.plusWeeks(i))).toList());
        assertThat(all).allMatch(m -> m.path("weekly").asBoolean());
        assertThat(all.get(0).path("id")).isEqualTo(first.path("meeting").path("id"));
        assertThat(notifications(SALMA)).isEqualTo(1);
        assertThat(notifications(NADIA)).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT message FROM notification WHERE org_id = ? AND recipient = ?",
                                String.class,
                                ORG,
                                SALMA.id()))
                .contains("chaque semaine pendant 12 semaines");

        // Chaque occurrence a ses invités, son ordre du jour, son code et sa salle.
        for (JsonNode m : all) {
            JsonNode v = json(call(OMAR, get("/api/v1/meetings/" + m.path("id").asLong())));
            assertThat(v.path("participants")).hasSize(3);
            assertThat(v.path("agenda")).hasSize(1);
        }
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(DISTINCT join_code) + COUNT(DISTINCT room_key)"
                                        + " FROM meeting WHERE org_id = ?",
                                Long.class,
                                ORG))
                .isEqualTo(24);
    }

    @Test
    void availabilityCoversEveryWeek() throws Exception {
        call(
                        SALMA,
                        post("/api/v1/absences")
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of(
                                                        "startDate",
                                                        TEN.plusWeeks(1).toLocalDate(),
                                                        "endDate",
                                                        TEN.plusWeeks(1).toLocalDate(),
                                                        "reason",
                                                        "LEAVE"))))
                .andExpect(status().isCreated());
        JsonNode salma = null;
        for (JsonNode line : json(availability(3).andExpect(status().isOk()))) {
            if (SALMA.id().equals(line.path("userId").asText())) {
                salma = line;
            } else {
                assertThat(line.has("later")).isFalse();
            }
        }
        assertThat(salma.path("state").asText()).isEqualTo("FREE");
        assertThat(salma.path("later").toString())
                .isEqualTo(
                        "[{\"date\":\""
                                + TEN.plusWeeks(1).toLocalDate()
                                + "\",\"state\":\"ABSENT\"}]");
        availability(13)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("MEETING_WEEKS")));
    }

    private ResultActions availability(int weeks) throws Exception {
        return call(
                OMAR,
                get("/api/v1/meetings/availability")
                        .param("start", iso(TEN))
                        .param("end", iso(TEN.plusHours(1)))
                        .param("weeks", String.valueOf(weeks)));
    }

    @Test
    void anOccurrenceBeyondThreeMonthsCreatesNothing() throws Exception {
        plan(OpenSlot.in(40, 10), 12)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("MEETING_TOO_FAR")));
        assertThat(count()).isZero();
        assertThat(notifications(SALMA)).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 1, 13})
    void twoToTwelveWeeks(int weeks) throws Exception {
        plan(TEN, weeks)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("MEETING_WEEKS")));
        assertThat(count()).isZero();
    }

    @Test
    void eachOccurrenceIsChangedAndCancelledAlone() throws Exception {
        plan(TEN, 12).andExpect(status().isCreated());
        JsonNode all = upcoming();
        long second = all.get(1).path("id").asLong();
        long third = all.get(2).path("id").asLong();

        call(OMAR, post("/api/v1/meetings/" + third + "/cancel")).andExpect(status().isOk());
        assertThat(upcoming()).hasSize(11);

        Map<String, Object> moved = body(TEN.plusWeeks(1).plusHours(2), 5);
        call(
                        OMAR,
                        put("/api/v1/meetings/" + second)
                                .content(objectMapper.writeValueAsString(moved)))
                .andExpect(status().isOk());
        JsonNode after = upcoming();
        assertThat(after).hasSize(11);
        assertThat(after.get(1).path("startTime").asText())
                .isEqualTo(iso(TEN.plusWeeks(1).plusHours(2)));
        assertThat(after.get(2).path("startTime").asText()).isEqualTo(iso(TEN.plusWeeks(3)));
    }

    @Test
    void aSingleMeetingIsNotWeekly() throws Exception {
        plan(TEN, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.meeting.weekly").value(false));
        assertThat(count()).isEqualTo(1);
    }
}
