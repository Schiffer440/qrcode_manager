package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Eleve;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface EleveRepository extends JpaRepository<Eleve, Long> {
    List<Eleve> findByPromotion_IdOrderByIdAsc(Long promotionId);

    /** Fiche élève d'un compte (pour connaître sa promotion), vide si le compte n'est pas un élève. */
    Optional<Eleve> findFirstByCompte_Id(Long compteId);
}
