package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Salle;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.List;

public interface SalleRepository extends JpaRepository<Salle, Long> {
    boolean existsByNumero(Integer numero);

    /** Numéro déjà pris par une autre salle que celle qu'on modifie. */
    boolean existsByNumeroAndIdNot(Integer numero, Long id);

    List<Salle> findAllByOrderByNumeroAsc();

    /** La salle, verrouillée jusqu'à la fin de la transaction (voir PromotionRepository.verrouiller). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Salle s where s.id = :id")
    Optional<Salle> verrouiller(@Param("id") Long id);
}
