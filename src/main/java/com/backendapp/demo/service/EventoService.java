package com.backendapp.demo.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.backendapp.demo.domain.EstadoProyecto;
import com.backendapp.demo.domain.Evento;
import com.backendapp.demo.domain.Proyecto;
import com.backendapp.demo.dto.EventoDto;
import com.backendapp.demo.dto.EventoRequest;
import com.backendapp.demo.repository.EventoRepository;
import com.backendapp.demo.repository.ProyectoRepository;

/**
 * Eventos (sesiones) de un curso con la ubicacion del recinto: latitud, longitud y radio en metros
 * contra los que la app movil valida la asistencia. Lectura para cualquier usuario autenticado;
 * escritura para ADMINISTRADOR y COORDINADOR (ver SecurityConfiguration).
 */
@Service
public class EventoService {

    static final String MENSAJE_QUORUM = "El quórum mínimo no puede superar los cupos máximos";
    static final String MENSAJE_CURSO_FINALIZADO = "No se pueden agregar eventos a un curso finalizado";

    private final EventoRepository eventoRepository;
    private final ProyectoRepository proyectoRepository;

    public EventoService(EventoRepository eventoRepository, ProyectoRepository proyectoRepository) {
        this.eventoRepository = eventoRepository;
        this.proyectoRepository = proyectoRepository;
    }

    /** Eventos del curso ordenados por fecha. */
    @Transactional(readOnly = true)
    public List<EventoDto> listar(Long cursoId) {
        buscarCurso(cursoId);
        return eventoRepository.findByProyecto_IdOrderByFechaHoraAsc(cursoId).stream()
                .map(EventoService::toDto)
                .toList();
    }

    @Transactional
    public EventoDto crear(Long cursoId, EventoRequest request) {
        Proyecto curso = buscarCurso(cursoId);
        if (curso.getEstado() == EstadoProyecto.FINALIZADO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MENSAJE_CURSO_FINALIZADO);
        }
        validarQuorum(request);
        Evento evento = new Evento(curso, request.nombre().trim(), request.fechaHora(), request.cuposMaximos(),
                request.quorumMinimo(), request.recinto().trim(), request.direccion().trim(),
                request.latitud(), request.longitud(), request.radioMetros());
        return toDto(eventoRepository.save(evento));
    }

    @Transactional
    public EventoDto editar(Long cursoId, Long eventoId, EventoRequest request) {
        buscarCurso(cursoId);
        Evento evento = eventoRepository.findById(eventoId)
                .filter(e -> e.getProyecto().getId().equals(cursoId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Evento no encontrado"));
        validarQuorum(request);
        evento.actualizar(request.nombre().trim(), request.fechaHora(), request.cuposMaximos(),
                request.quorumMinimo(), request.recinto().trim(), request.direccion().trim(),
                request.latitud(), request.longitud(), request.radioMetros());
        return toDto(evento);
    }

    private Proyecto buscarCurso(Long cursoId) {
        return proyectoRepository.findById(cursoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Curso no encontrado"));
    }

    private static void validarQuorum(EventoRequest request) {
        if (request.quorumMinimo() > request.cuposMaximos()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, MENSAJE_QUORUM);
        }
    }

    private static EventoDto toDto(Evento e) {
        return new EventoDto(e.getId(), e.getProyecto().getId(), e.getNombre(), e.getFechaHora(),
                e.getCuposMaximos(), e.getQuorumMinimo(), e.getRecinto(), e.getDireccion(),
                e.getLatitud(), e.getLongitud(), e.getRadioMetros());
    }
}
