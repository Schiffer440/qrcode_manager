package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Compte;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface CompteRepository extends JpaRepository<Compte, Long> {
    boolean existsByMailIgnoreCase(String mail);

    /** Mail déjà pris par un autre compte que celui qu'on modifie. */
    boolean existsByMailIgnoreCaseAndIdNot(String mail, Long id);

    /** Compte à vérifier lors de la connexion (le mail ne tient pas compte de la casse). */
    Optional<Compte> findByMailIgnoreCase(String mail);
}
