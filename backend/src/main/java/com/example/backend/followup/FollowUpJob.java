package com.example.backend.followup;

import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class FollowUpJob {
    private final JdbcTemplate db;
    private final FollowUpPlans plans;

    public FollowUpJob(JdbcTemplate db, FollowUpPlans plans) {
        this.db = db;
        this.plans = plans;
    }

    @Scheduled(cron = "${atlas.follow-up.cron:0 */5 * * * *}")
    public void run() {
        String previous = TenantContext.getOrgId();
        try {
            db.query(
                    "select org_id,id from follow_up_plan where status in ('ACTIVE','PAUSED') order by id",
                    rs -> {
                        String org = rs.getString(1);
                        long id = rs.getLong(2);
                        try {
                            TenantContext.setOrgId(org);
                            plans.dispatch(org, id, LocalDateTime.now(FollowUpPlans.MOROCCO));
                        } catch (RuntimeException ex) {
                            LoggerFactory.getLogger(FollowUpJob.class)
                                    .warn(
                                            "Plan {} non traité : {}",
                                            id,
                                            ex.getClass().getSimpleName());
                        }
                    });
        } finally {
            if (previous == null) TenantContext.clear();
            else TenantContext.setOrgId(previous);
        }
    }
}
