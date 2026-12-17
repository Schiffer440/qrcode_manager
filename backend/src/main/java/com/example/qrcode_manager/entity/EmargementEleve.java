package com.example.qrcode_manager.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

/**
 * Ligne d'une feuille d'émargement : un élève attendu au cours, créée à la première ouverture de la
 * feuille (liste figée, ADR 0008). Le statut n'est pas stocké : présent si {@code heure} est renseignée.
 */
@Entity
@Table(
    name = "emargement_eleve",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_emargement_eleve",
        columnNames = {"emargement_id", "eleve_id"}
    )
)
public class EmargementEleve {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Heure de présence (pointage du formateur) ; null = absent. Contrat : {@code LigneEmargement.scanneLe}. */
    @Column(name = "heure")
    private OffsetDateTime heure;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emargement_id", nullable = false)
    private Emargement emargement;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "eleve_id", nullable = false)
    private Eleve eleve;

    /** Colonne de V1, gardée en phase avec {@code signeLe} (contrainte emargement_eleve_signe_ck). */
    @Column(name = "signe", nullable = false)
    private Boolean signe = false;

    /** Acte de signature (migration V4). */
    @Column(name = "signe_le")
    private OffsetDateTime signeLe;

    /**
     * Tracé de la signature : l'attribut {@code d} d'un chemin SVG, vérifié par {@code TraceSignature}
     * avant l'écriture (jamais un SVG complet). Rangé dans la colonne {@code signature_path} (V3, ADR 0014).
     */
    @Column(name = "signature_path")
    private String signature;

    public EmargementEleve() {}
    public Long getId() { return id; }
    public OffsetDateTime getHeure() { return heure; }
    public void setHeure(OffsetDateTime heure) { this.heure = heure; }
    public Emargement getEmargement() { return emargement; }
    public void setEmargement(Emargement emargement) { this.emargement = emargement; }
    public Eleve getEleve() { return eleve; }
    public void setEleve(Eleve eleve) { this.eleve = eleve; }
    public OffsetDateTime getSigneLe() { return signeLe; }
    public String getSignature() { return signature; }

    public boolean estPresent() { return heure != null; }

    public boolean estSignee() { return signeLe != null; }

    /** Enregistre la signature ; {@code signe} suit {@code signeLe}. */
    public void signer(String trace, OffsetDateTime le) {
        this.signature = trace;
        this.signeLe = le;
        this.signe = true;
    }
}
