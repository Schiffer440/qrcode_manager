package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Eleve;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface EleveRepository extends JpaRepository<Eleve, Long> {
    List<Eleve> findByPromotion_IdOrderByIdAsc(Long promotionId);
}
