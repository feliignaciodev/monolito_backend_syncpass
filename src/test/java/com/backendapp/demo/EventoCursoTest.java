package com.backendapp.demo;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/**
 * Eventos (sesiones) de un curso con su ubicacion. {@code @Transactional} deshace cada prueba al
 * terminar: la base H2 sobrevive al contexto y SyncTest espera exactamente los 6 eventos semilla.
 */
@Transactional
class EventoCursoTest extends PruebaBase {

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    private static String evento(String nombre, int cupos, int quorum, double lat, double lon, int radio) {
        return """
                {"nombre":"%s","fechaHora":1798000000000,"cuposMaximos":%d,"quorumMinimo":%d,
                 "recinto":"Sede UV 12","direccion":"Los Aromos 123, La Florida",
                 "latitud":%s,"longitud":%s,"radioMetros":%d}"""
                .formatted(nombre, cupos, quorum, lat, lon, radio);
    }

    @Test
    void listarEventosDeUnCursoConSuUbicacion() throws Exception {
        mockMvc.perform(get("/api/cursos/1/eventos").with(token("sub-v", "VOLUNTARIO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].proyectoId").value(1))
                .andExpect(jsonPath("$[0].latitud").isNumber())
                .andExpect(jsonPath("$[0].longitud").isNumber())
                .andExpect(jsonPath("$[0].radioMetros").value(300));
    }

    @Test
    void listarEventosDeCursoInexistenteResponde404() throws Exception {
        mockMvc.perform(get("/api/cursos/99999/eventos").with(token("sub-v", "VOLUNTARIO")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Curso no encontrado"));
    }

    @Test
    void coordinadorCreaYEditaUnEventoQueLlegaAlCatalogo() throws Exception {
        String creado = mockMvc.perform(post("/api/cursos/2/eventos").with(token("sub-coord", "COORDINADOR"))
                        .contentType(JSON).content(evento("  Sesión con mapa  ", 40, 10, -33.52, -70.59, 150)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.proyectoId").value(2))
                .andExpect(jsonPath("$.nombre").value("Sesión con mapa"))
                .andExpect(jsonPath("$.latitud").value(-33.52))
                .andExpect(jsonPath("$.radioMetros").value(150))
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(creado, "$.id");

        mockMvc.perform(put("/api/cursos/2/eventos/" + id).with(token("sub-admin", "ADMINISTRADOR"))
                        .contentType(JSON).content(evento("Sesión movida", 40, 10, -33.45, -70.66, 80)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Sesión movida"))
                .andExpect(jsonPath("$.longitud").value(-70.66))
                .andExpect(jsonPath("$.radioMetros").value(80));

        mockMvc.perform(get("/api/sync/catalogo").with(token("sub-v", "VOLUNTARIO")))
                .andExpect(jsonPath("$.eventos[*].nombre", hasItem("Sesión movida")));
    }

    @Test
    void voluntarioNoPuedeCrearNiEditarEventos() throws Exception {
        mockMvc.perform(post("/api/cursos/1/eventos").with(token("sub-v", "VOLUNTARIO"))
                        .contentType(JSON).content(evento("x", 10, 1, -33.5, -70.6, 100)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Acceso restringido: se requiere rol COORDINADOR"));
        mockMvc.perform(put("/api/cursos/1/eventos/1").with(token("sub-v", "VOLUNTARIO"))
                        .contentType(JSON).content(evento("x", 10, 1, -33.5, -70.6, 100)))
                .andExpect(status().isForbidden());
    }

    @Test
    void coordenadasYRadioFueraDeRangoResponden400() throws Exception {
        mockMvc.perform(post("/api/cursos/1/eventos").with(token("sub-coord", "COORDINADOR"))
                        .contentType(JSON).content(evento("x", 10, 1, -91, -70.6, 100)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("La latitud debe estar entre -90 y 90"));
        mockMvc.perform(post("/api/cursos/1/eventos").with(token("sub-coord", "COORDINADOR"))
                        .contentType(JSON).content(evento("x", 10, 1, -33.5, 181, 100)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("La longitud debe estar entre -180 y 180"));
        mockMvc.perform(post("/api/cursos/1/eventos").with(token("sub-coord", "COORDINADOR"))
                        .contentType(JSON).content(evento("x", 10, 1, -33.5, -70.6, 5)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("El radio debe ser de al menos 10 metros"));
    }

    @Test
    void quorumMayorQueLosCuposResponde400() throws Exception {
        mockMvc.perform(post("/api/cursos/1/eventos").with(token("sub-coord", "COORDINADOR"))
                        .contentType(JSON).content(evento("x", 10, 11, -33.5, -70.6, 100)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("El quórum mínimo no puede superar los cupos máximos"));
    }

    @Test
    void editarEventoDeOtroCursoResponde404() throws Exception {
        // El evento 1 pertenece al curso 1
        mockMvc.perform(put("/api/cursos/2/eventos/1").with(token("sub-coord", "COORDINADOR"))
                        .contentType(JSON).content(evento("x", 10, 1, -33.5, -70.6, 100)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Evento no encontrado"));
    }

    @Test
    void noSeAgreganEventosAUnCursoFinalizado() throws Exception {
        mockMvc.perform(patch("/api/cursos/3/desactivar").with(token("sub-admin", "ADMINISTRADOR")))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/cursos/3/eventos").with(token("sub-coord", "COORDINADOR"))
                        .contentType(JSON).content(evento("x", 10, 1, -33.5, -70.6, 100)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("No se pueden agregar eventos a un curso finalizado"));
    }
}
