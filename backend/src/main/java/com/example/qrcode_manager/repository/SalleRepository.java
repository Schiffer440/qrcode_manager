package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Salle;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SalleRepository extends JpaRepository<Salle, Long> {
    boolean existsByNumero(Integer numero);

    /** Numéro déjà pris par une autre salle que celle qu'on modifie. */
    boolean existsByNumeroAndIdNot(Integer numero, Long id);

    List<Salle> findAllByOrderByNumeroAsc();
}
