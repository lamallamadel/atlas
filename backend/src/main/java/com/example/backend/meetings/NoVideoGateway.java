package com.example.backend.meetings;

import org.springframework.stereotype.Component;

/** Pas encore de serveur de visio (SF-32, lot 3) : la salle n'est pas proposée. */
@Component
class NoVideoGateway implements VideoGateway {

    @Override
    public boolean ready() {
        return false;
    }
}
