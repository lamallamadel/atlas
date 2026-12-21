package com.example.backend.calendar;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/** Plage occupée relevée dans l'agenda externe (heure locale de l'agence). */
@Entity
@Table(name = "calendar_busy_block")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class CalendarBusyBlock extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Connexion du socle des intégrations ({@code integration_connection}). */
    @Column(name = "integration_connection_id", nullable = false)
    private Long connectionId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    public Long getId() {
        return id;
    }

    public Long getConnectionId() {
        return connectionId;
    }

    public void setConnectionId(Long v) {
        this.connectionId = v;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String v) {
        this.userId = v;
    }

    public LocalDateTime getStartAt() {
        return startAt;
    }

    public void setStartAt(LocalDateTime v) {
        this.startAt = v;
    }

    public LocalDateTime getEndAt() {
        return endAt;
    }

    public void setEndAt(LocalDateTime v) {
        this.endAt = v;
    }
}
