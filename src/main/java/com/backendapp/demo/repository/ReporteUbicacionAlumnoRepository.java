package com.backendapp.demo.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backendapp.demo.domain.ReporteUbicacionAlumno;

public interface ReporteUbicacionAlumnoRepository extends JpaRepository<ReporteUbicacionAlumno, Long> {

    /** Ubicación más reciente reportada por un estudiante en un evento. */
    ReporteUbicacionAlumno findTopByEvento_IdAndParticipanteIdOrderByReportadoEnDesc(
            Long eventoId, String participanteId);
}
