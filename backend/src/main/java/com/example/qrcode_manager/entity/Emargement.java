package com.example.qrcode_manager.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

/**
 * Feuille d'émargement d'un cours (une seule par cours), créée à la première ouverture.
 *
 * <p>États (migration V4, ADR 0014) :
 * <ul>
 *   <li>ouverte : {@code ouverte} vrai, {@code valideeLe} null — pointage, demande et signature possibles ;</li>
 *   <li>fermée : {@code ouverte} faux, {@code valideeLe} null — suspendue, peut être rouverte ;</li>
 *   <li>validée : {@code valideeLe} renseignée — figée, elle fait foi.</li>
 * </ul>
 * {@code valide} (colonne de V1) est gardée en phase : vraie exactement quand la feuille est validée
 * (contrainte {@code emargement_valide_ck}).
 */
@Entity
@Table(name = "emargement")
public class Emargement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "valide", nullable = false)
    private Boolean valide = false;

    /** Une seule feuille par cours : contrainte unique de V1. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cours", nullable = false, unique = true)
    private Cours cours;

    /** Première ouverture (contrat : {@code Cours.emargementOuvertLe}). */
    @Column(name = "date_creation", nullable = false)
    private OffsetDateTime dateCreation;

    /** Pointage, demande de signature et signature possibles (contrat : {@code Cours.emargementOuvert}). */
    @Column(name = "ouverte", nullable = false)
    private Boolean ouverte = true;

    /** Envoi de la demande de signature aux élèves notés présents ; null tant qu'elle n'est pas envoyée. */
    @Column(name = "signature_demandee_le")
    private OffsetDateTime signatureDemandeeLe;

    /** Validation par le formateur : la feuille ne change plus ensuite. */
    @Column(name = "validee_le")
    private OffsetDateTime valideeLe;

    public Emargement() {}
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Boolean getValide() { return valide; }
    public Cours getCours() { return cours; }
    public void setCours(Cours cours) { this.cours = cours; }
    public OffsetDateTime getDateCreation() { return dateCreation; }
    public void setDateCreation(OffsetDateTime dateCreation) { this.dateCreation = dateCreation; }
    public Boolean getOuverte() { return ouverte; }
    public void setOuverte(Boolean ouverte) { this.ouverte = ouverte; }
    public OffsetDateTime getSignatureDemandeeLe() { return signatureDemandeeLe; }
    public void setSignatureDemandeeLe(OffsetDateTime signatureDemandeeLe) { this.signatureDemandeeLe = signatureDemandeeLe; }
    public OffsetDateTime getValideeLe() { return valideeLe; }

    /** Valide et ferme la feuille ; {@code valide} suit {@code valideeLe}. */
    public void valider(OffsetDateTime le) {
        this.valideeLe = le;
        this.valide = true;
        this.ouverte = false;
    }

    public boolean estValidee() { return valideeLe != null; }

    /** Pointage, demande de signature et signature ne sont possibles que sur une feuille ouverte et non validée. */
    public boolean estModifiable() { return Boolean.TRUE.equals(ouverte) && valideeLe == null; }
}
