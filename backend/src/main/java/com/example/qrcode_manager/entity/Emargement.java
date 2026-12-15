package com.example.qrcode_manager.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "emargement")
public class Emargement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "valide", nullable = false)
    private Boolean valide = false;

    // Une seule feuille d'emargement par cours : contrainte UNIQUE a ajouter en base.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cours", nullable = false, unique = true)
    private Cours cours;

    @Column(name = "date_creation", nullable = false)
    private OffsetDateTime dateCreation;

    public Emargement() {}
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Boolean getValide() { return valide; }
    public void setValide(Boolean valide) { this.valide = valide; }
    public Cours getCours() { return cours; }
    public void setCours(Cours cours) { this.cours = cours; }
    public OffsetDateTime getDateCreation() { return dateCreation; }
    public void setDateCreation(OffsetDateTime dateCreation) { this.dateCreation = dateCreation; }
}
