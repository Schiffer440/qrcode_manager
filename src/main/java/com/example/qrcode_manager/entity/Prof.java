package com.example.qrcode_manager.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "prof")
public class Prof {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "compte", nullable = false)
    private Compte compte;

    public Prof() {}
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Compte getCompte() { return compte; }
    public void setCompte(Compte compte) { this.compte = compte; }
}
