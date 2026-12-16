package com.example.qrcode_manager.service;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Mots de passe provisoires des élèves importés : 12 caractères tirés par {@link SecureRandom}
 * dans un alphabet sans caractères qu'on confond à la lecture (0/O, 1/l/I), soit environ 70 bits.
 */
@Component
public class GenerateurMotDePasse {
    static final String ALPHABET = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int LONGUEUR = 12;

    private final SecureRandom alea = new SecureRandom();

    public String generer() {
        StringBuilder motDePasse = new StringBuilder(LONGUEUR);
        for (int i = 0; i < LONGUEUR; i++) {
            motDePasse.append(ALPHABET.charAt(alea.nextInt(ALPHABET.length())));
        }
        return motDePasse.toString();
    }
}
