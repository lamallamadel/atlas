package com.example.backend.meetings;

/** Le serveur de visio n'est pas réglé, ne répond pas ou refuse l'appel. */
public class VideoUnavailableException extends RuntimeException {

    public VideoUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
