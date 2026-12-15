package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Emargement;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface EmargementRepository extends JpaRepository<Emargement, Long> {
    Optional<Emargement> findByCours_Id(Long coursId);
}
