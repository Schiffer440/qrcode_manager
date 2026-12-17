package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.SalleRequest;
import com.example.qrcode_manager.dto.SalleResponse;
import com.example.qrcode_manager.entity.Salle;
import com.example.qrcode_manager.repository.CoursRepository;
import com.example.qrcode_manager.repository.SalleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class SalleService {
    private final SalleRepository repository;
    private final CoursRepository coursRepository;

    public SalleService(SalleRepository repository, CoursRepository coursRepository) {
        this.repository = repository;
        this.coursRepository = coursRepository;
    }

    /** Toutes les salles, par numéro croissant. */
    @Transactional(readOnly = true)
    public List<SalleResponse> findAll() {
        return repository.findAllByOrderByNumeroAsc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public SalleResponse create(SalleRequest request) {
        if (repository.existsByNumero(request.numero())) {
            throw numeroDejaUtilise(request.numero());
        }
        Salle s = new Salle();
        s.setNumero(request.numero());
        return toResponse(repository.save(s));
    }

    @Transactional
    public SalleResponse update(Long id, SalleRequest request) {
        Salle s = trouver(id);
        if (repository.existsByNumeroAndIdNot(request.numero(), id)) {
            throw numeroDejaUtilise(request.numero());
        }
        s.setNumero(request.numero());
        return toResponse(s);
    }

    /**
     * Supprime une salle où aucun cours n'a lieu (sinon 409). Les promos dont c'était la salle
     * attitrée n'en ont simplement plus (clé étrangère {@code on delete set null}, migration V2).
     */
    @Transactional
    public void delete(Long id) {
        Salle s = trouver(id);
        if (coursRepository.existsBySalle_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Des cours ont lieu dans cette salle : elle ne peut pas être supprimée.");
        }
        repository.delete(s);
    }

    private Salle trouver(Long id) {
        return repository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Salle introuvable."));
    }

    private static ResponseStatusException numeroDejaUtilise(Integer numero) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "La salle " + numero + " existe déjà.");
    }

    private SalleResponse toResponse(Salle s) { return new SalleResponse(s.getId(), s.getNumero()); }
}
