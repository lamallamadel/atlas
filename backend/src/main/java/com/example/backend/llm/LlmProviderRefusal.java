package com.example.backend.llm;

/** Le brain a refusé la configuration (clé, modèle, adresse) ou n'a pas pu la tester. */
public class LlmProviderRefusal extends RuntimeException {

    private final String code;

    public LlmProviderRefusal(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
