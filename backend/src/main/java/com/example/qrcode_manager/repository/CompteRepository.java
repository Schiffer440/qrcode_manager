package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Compte;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompteRepository extends JpaRepository<Compte, Long> {
    boolean existsByMailIgnoreCase(String mail);
}
