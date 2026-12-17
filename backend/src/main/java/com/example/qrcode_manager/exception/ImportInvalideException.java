package com.example.qrcode_manager.exception;

import com.example.qrcode_manager.service.LecteurCsvEleves.ErreurLigne;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Import CSV refusé : réponse 400 au format problem details, avec la liste des lignes à corriger
 * dans la propriété {@code lignes} (contrat : {@code ProblemDetail.lignes}). Aucun élève n'est créé.
 */
public class ImportInvalideException extends ErrorResponseException {

    public ImportInvalideException(List<ErreurLigne> erreurs) {
        super(HttpStatus.BAD_REQUEST, corps(erreurs), null);
    }

    private static ProblemDetail corps(List<ErreurLigne> erreurs) {
        String detail = erreurs.size() == 1
            ? "Une ligne est à corriger : aucun élève n'a été créé."
            : erreurs.size() + " lignes sont à corriger : aucun élève n'a été créé.";
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        probleme.setTitle("Fichier refusé");
        probleme.setProperty("lignes", erreurs);
        return probleme;
    }
}
