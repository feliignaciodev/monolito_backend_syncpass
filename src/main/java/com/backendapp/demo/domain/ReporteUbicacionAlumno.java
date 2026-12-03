package com.backendapp.demo.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Última ubicación reportada por el dispositivo de un estudiante para un evento.
 * Complementa la ubicación del docente: en el flujo QR el servidor exige que ambos
 * estén dentro del área configurada en el evento.
 */
@Entity
@Table(name = "reporte_ubicacion_alumno", indexes = @Index(
        name = "ix_reporte_ubicacion",
        columnList = "evento_id, participante_id, reportado_en"))
@Getter
@Setter
@NoArgsConstructor
public class ReporteUbicacionAlumno {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "evento_id", nullable = false)
    private Evento evento;

    @Column(name = "participante_id", nullable = false, length = 40)
    private String participanteId;

    @Column(nullable = false)
    private Double latitud;

    @Column(nullable = false)
    private Double longitud;

    /** Milisegundos epoch en que el teléfono del alumno envió la coordenada. */
    @Column(name = "reportado_en", nullable = false)
    private Long reportadoEn;

    public ReporteUbicacionAlumno(Evento evento, String participanteId, Double latitud, Double longitud,
            Long reportadoEn) {
        this.evento = evento;
        this.participanteId = participanteId;
        this.latitud = latitud;
        this.longitud = longitud;
        this.reportadoEn = reportadoEn;
    }
}
