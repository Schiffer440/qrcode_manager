package com.example.qrcode_manager.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "promotion")
public class Promotion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nom", nullable = false)
    private String nom;

    /** Salle attitrée : proposée par défaut à la création d'un cours de la promo ; null si aucune (V2). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salle")
    private Salle salle;

    public Promotion() {}
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }
    public Salle getSalle() { return salle; }
    public void setSalle(Salle salle) { this.salle = salle; }
}
