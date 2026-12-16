package com.example.qrcode_manager.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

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

    // TIMESTAMPTZ : null tant que l'eleve n'a pas emarge.
    @Column(name = "heure")
    private OffsetDateTime heure;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emargement_id", nullable = false)
    private Emargement emargement;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "eleve_id", nullable = false)
    private Eleve eleve;

    @Column(name = "signe", nullable = false)
    private Boolean signe = false;

    @Column(name = "signature_path", nullable = true)
    private String signaturePath;

    public EmargementEleve() {}
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public OffsetDateTime getHeure() { return heure; }
    public void setHeure(OffsetDateTime heure) { this.heure = heure; }
    public Emargement getEmargement() { return emargement; }
    public void setEmargement(Emargement emargement) { this.emargement = emargement; }
    public Eleve getEleve() { return eleve; }
    public void setEleve(Eleve eleve) { this.eleve = eleve; }
    public Boolean getSigne() { return signe; }
    public void setSigne(Boolean signe) { this.signe = signe; }
}
