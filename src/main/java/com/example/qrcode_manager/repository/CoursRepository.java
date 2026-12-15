package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Cours;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CoursRepository extends JpaRepository<Cours, Long> {
    List<Cours> findByJourOrderByHeureDebutAsc(java.time.LocalDate jour);
    List<Cours> findByPromotion_IdOrderByJourAscHeureDebutAsc(Long promotionId);
}
