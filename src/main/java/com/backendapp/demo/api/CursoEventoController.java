package com.backendapp.demo.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.backendapp.demo.dto.EventoDto;
import com.backendapp.demo.dto.EventoRequest;
import com.backendapp.demo.service.EventoService;

import jakarta.validation.Valid;

/**
 * Eventos (sesiones) de un curso con su ubicacion. GET para cualquier usuario autenticado;
 * POST y PUT para ADMINISTRADOR y COORDINADOR.
 */
@RestController
@RequestMapping("/api/cursos/{cursoId}/eventos")
public class CursoEventoController {

    private final EventoService eventoService;

    public CursoEventoController(EventoService eventoService) {
        this.eventoService = eventoService;
    }

    @GetMapping
    public List<EventoDto> listar(@PathVariable("cursoId") Long cursoId) {
        return eventoService.listar(cursoId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventoDto crear(@PathVariable("cursoId") Long cursoId, @Valid @RequestBody EventoRequest request) {
        return eventoService.crear(cursoId, request);
    }

    @PutMapping("/{eventoId}")
    public EventoDto editar(@PathVariable("cursoId") Long cursoId, @PathVariable("eventoId") Long eventoId,
            @Valid @RequestBody EventoRequest request) {
        return eventoService.editar(cursoId, eventoId, request);
    }
}
