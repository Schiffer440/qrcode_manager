package com.example.qrcode_manager.service;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

/**
 * Tri des listes de l'administration dans l'ordre d'un annuaire français : « Élodie » entre
 * « Durand » et « Fabre », sans tenir compte de la casse. L'ordre de PostgreSQL dépend de la
 * collation de la base (différente entre l'image Docker locale et Supabase) : on trie donc ici.
 */
final class OrdreAlphabetique {
    private OrdreAlphabetique() {}

    /** Un nouveau comparateur à chaque appel : un {@link Collator} n'est pas fait pour être partagé entre threads. */
    static Comparator<String> francais() {
        Collator collator = Collator.getInstance(Locale.FRENCH);
        collator.setStrength(Collator.SECONDARY);
        return collator::compare;
    }
}
