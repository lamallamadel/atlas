-- Atlas Meeting (SF-32) : réunions d'équipe et absences des membres.
-- Le client n'y figure jamais ; linked_id n'est pas une clé vers le dossier : une réunion reste
-- lisible quand son dossier est archivé, et l'accès au dossier se vérifie à la lecture.

CREATE TABLE member_absence (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    reason VARCHAR(20) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT ck_member_absence_dates CHECK (end_date >= start_date),
    CONSTRAINT ck_member_absence_reason CHECK (reason IN ('LEAVE', 'TRAINING', 'OTHER'))
);
CREATE INDEX idx_member_absence_member ON member_absence (org_id, user_id, start_date);

CREATE TABLE meeting (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    title VARCHAR(120) NOT NULL,
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE NOT NULL,
    status VARCHAR(20) NOT NULL,
    host_id VARCHAR(255) NOT NULL,
    join_code VARCHAR(9) NOT NULL,
    room_key VARCHAR(64) NOT NULL,
    linked_kind VARCHAR(20),
    linked_id BIGINT,
    reminded_at TIMESTAMP WITH TIME ZONE,
    started_at TIMESTAMP WITH TIME ZONE,
    ended_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_meeting_org_id UNIQUE (org_id, id),
    CONSTRAINT uk_meeting_join_code UNIQUE (org_id, join_code),
    CONSTRAINT uk_meeting_room_key UNIQUE (room_key),
    CONSTRAINT ck_meeting_dates CHECK (end_time > start_time),
    CONSTRAINT ck_meeting_status CHECK (status IN ('PLANNED', 'LIVE', 'ENDED', 'CANCELLED')),
    CONSTRAINT ck_meeting_linked_kind CHECK (linked_kind IN ('ANNONCE', 'DOSSIER')),
    CONSTRAINT ck_meeting_link CHECK (
        (linked_kind IS NULL AND linked_id IS NULL)
        OR (linked_kind IS NOT NULL AND linked_id IS NOT NULL))
);
CREATE INDEX idx_meeting_status_start ON meeting (org_id, status, start_time);

CREATE TABLE meeting_participant (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    meeting_id BIGINT NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    reply VARCHAR(20) NOT NULL,
    joined_at TIMESTAMP WITH TIME ZONE,
    left_at TIMESTAMP WITH TIME ZONE,
    attendance VARCHAR(20),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_meeting_participant_meeting FOREIGN KEY (org_id, meeting_id)
        REFERENCES meeting (org_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_meeting_participant UNIQUE (meeting_id, user_id),
    CONSTRAINT ck_meeting_participant_reply CHECK (reply IN ('PENDING', 'ACCEPTED', 'DECLINED')),
    CONSTRAINT ck_meeting_participant_attendance
        CHECK (attendance IN ('PRESENT', 'EXCUSED', 'ABSENT'))
);
CREATE INDEX idx_meeting_participant_user ON meeting_participant (org_id, user_id);

CREATE TABLE meeting_agenda_item (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    meeting_id BIGINT NOT NULL,
    position INTEGER NOT NULL,
    title VARCHAR(200) NOT NULL,
    done BOOLEAN NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_meeting_agenda_item_meeting FOREIGN KEY (org_id, meeting_id)
        REFERENCES meeting (org_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_meeting_agenda_item_meeting ON meeting_agenda_item (org_id, meeting_id);

CREATE TABLE meeting_decision (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    meeting_id BIGINT NOT NULL,
    text VARCHAR(500) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_meeting_decision_meeting FOREIGN KEY (org_id, meeting_id)
        REFERENCES meeting (org_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_meeting_decision_meeting ON meeting_decision (org_id, meeting_id);

CREATE TABLE meeting_action (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    meeting_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    assignee_id VARCHAR(255) NOT NULL,
    due_date DATE NOT NULL,
    sent_at TIMESTAMP WITH TIME ZONE,
    task_id BIGINT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_meeting_action_meeting FOREIGN KEY (org_id, meeting_id)
        REFERENCES meeting (org_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_meeting_action_task FOREIGN KEY (task_id) REFERENCES task (id) ON DELETE SET NULL,
    CONSTRAINT uk_meeting_action_task UNIQUE (task_id)
);
CREATE INDEX idx_meeting_action_meeting ON meeting_action (org_id, meeting_id);
