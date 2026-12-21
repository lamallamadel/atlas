package com.example.backend.calendar;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Google Agenda et Outlook inscrits au socle des intégrations (SF-15, lot 1.4). */
@Configuration
public class CalendarConnectorConfig {

    @Bean
    public CalendarConnector googleCalendarConnector(GoogleCalendarProvider google) {
        return new CalendarConnector(google, GoogleCalendarProvider.SCOPES);
    }

    @Bean
    public CalendarConnector microsoftCalendarConnector(MicrosoftCalendarProvider microsoft) {
        return new CalendarConnector(microsoft, MicrosoftCalendarProvider.SCOPES);
    }
}
