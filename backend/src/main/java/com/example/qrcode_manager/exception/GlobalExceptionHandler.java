package com.example.qrcode_manager.exception;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Toutes les erreurs de l'API au format problem details (RFC 9457) : {@code { status, title, detail }},
 * attendu par le front (contrat : {@code ProblemDetail} dans models.ts).
 *
 * <p>En étendant {@link ResponseEntityExceptionHandler}, les erreurs de Spring MVC (corps illisible,
 * paramètre manquant, fichier trop gros…) et les {@code ResponseStatusException} des services sont déjà
 * rendues dans ce format ; on n'ajoute que le détail par champ des erreurs de validation et le cas des
 * contraintes de la base.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /** 400 de validation : un message par champ dans la propriété {@code champs}. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        Map<String, String> champs = new LinkedHashMap<>();
        for (FieldError erreur : ex.getBindingResult().getFieldErrors()) {
            champs.putIfAbsent(erreur.getField(), erreur.getDefaultMessage());
        }
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(status, "Les données envoyées sont invalides.");
        probleme.setTitle("Données invalides");
        probleme.setProperty("champs", champs);
        return handleExceptionInternal(ex, probleme, headers, status, request);
    }

    /**
     * 409 quand la base refuse une écriture (doublon arrivé entre la vérification du service et l'écriture,
     * clé étrangère). Le message de PostgreSQL n'est jamais renvoyé : il décrit le schéma.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleIntegrity(DataIntegrityViolationException ex) {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
            "Opération impossible : elle entre en conflit avec des données existantes.");
        probleme.setTitle("Conflit");
        return probleme;
    }
}
