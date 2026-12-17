package com.example.qrcode_manager.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Origines autorisées à appeler l'API depuis un navigateur (préfixe {@code app.cors}, voir
 * application.properties ; variable d'environnement CORS_ORIGINES, séparées par des virgules).
 *
 * <p>Nécessaire même derrière le proxy Netlify (ADR 0015) : le navigateur envoie l'en-tête
 * {@code Origin} sur tout POST/PATCH/DELETE, et Spring le compare à l'hôte de Render, pas à celui
 * de Netlify. Sans l'origine du front dans cette liste, ces requêtes sont refusées en 403
 * « Invalid CORS request ».
 *
 * @param origines origines exactes ({@code https://hote[:port]}), jamais {@code *}
 */
@ConfigurationProperties("app.cors")
public record CorsProperties(List<String> origines) {

    public CorsProperties {
        origines = origines == null ? List.of() : origines.stream().map(String::strip).filter(o -> !o.isEmpty()).toList();
        if (origines.stream().anyMatch(o -> o.contains("*"))) {
            // Un joker ouvrirait l'API à n'importe quel site : refus au démarrage plutôt qu'en silence.
            throw new IllegalStateException("app.cors.origines (CORS_ORIGINES) ne doit pas contenir de joker « * ».");
        }
    }
}
