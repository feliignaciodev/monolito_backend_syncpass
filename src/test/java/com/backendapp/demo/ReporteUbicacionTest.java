package com.backendapp.demo;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.backendapp.demo.domain.Evento;
import com.backendapp.demo.domain.ReporteUbicacionAlumno;
import com.backendapp.demo.repository.EventoRepository;
import com.backendapp.demo.repository.ReporteUbicacionAlumnoRepository;

/** Ubicación del alumno y validación de doble lado en el flujo QR. */
class ReporteUbicacionTest extends PruebaBase {

    private static final String ALUMNO = "BENEFICIARIO";

    @Autowired
    private ReporteUbicacionAlumnoRepository reporteRepository;

    @Autowired
    private EventoRepository eventoRepository;

    @Test
    void elAlumnoPuedeReportarSuUbicacionYSeValidanLosRangos() throws Exception {
        reportar("W-alumno-1", 1, -33.5226, -70.5984).andExpect(status().isCreated());

        mockMvc.perform(post("/api/sync/ubicaciones").with(token("sub-alumno", ALUMNO))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"eventoId":1,"participanteId":"W-alumno-1","latitud":200,"longitud":-70.5984}
                        """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void asistenciaQRAceptadaCuandoDocenteYAlumnoEstanDentroDelArea() throws Exception {
        reportar("W-alumno-2", 1, -33.5226, -70.5984).andExpect(status().isCreated());

        subir("a-qr-ok", "W-alumno-2", true)
                .andExpect(jsonPath("$.aceptados", contains("a-qr-ok")))
                .andExpect(jsonPath("$.rechazados", empty()));
    }

    @Test
    void sinReporteDelAlumnoLaAsistenciaQRSeRechaza() throws Exception {
        subir("a-qr-sin-reporte", "W-sin-reporte", true)
                .andExpect(jsonPath("$.aceptados", empty()))
                .andExpect(jsonPath("$.rechazados", hasSize(1)))
                .andExpect(jsonPath("$.rechazados[0].motivo")
                        .value("El alumno no ha reportado su ubicación para este evento"));
    }

    @Test
    void reporteDelAlumnoFueraDelAreaSeRechaza() throws Exception {
        // Coordenadas del evento 4 (a ~4,4 km del evento 1, cuyo radio es 300 m)
        reportar("W-alumno-lejos", 1, -33.5610, -70.5850).andExpect(status().isCreated());

        subir("a-qr-lejos", "W-alumno-lejos", true)
                .andExpect(jsonPath("$.aceptados", empty()))
                .andExpect(jsonPath("$.rechazados[0].motivo")
                        .value("La ubicación del alumno está fuera del área configurada del evento"));
    }

    @Test
    void reporteAntiguoSeRechazaPorLaVentanaDeCincoMinutos() throws Exception {
        Evento evento = eventoRepository.findById(1L).orElseThrow();
        reporteRepository.save(new ReporteUbicacionAlumno(evento, "W-alumno-viejo",
                -33.5226, -70.5984, System.currentTimeMillis() - 10 * 60 * 1000L));

        subir("a-qr-viejo", "W-alumno-viejo", true)
                .andExpect(jsonPath("$.aceptados", empty()))
                .andExpect(jsonPath("$.rechazados[0].motivo")
                        .value("La ubicación del alumno tiene más de 5 minutos"));
    }

    @Test
    void laMarcaOfflineDelPropioAlumnoNoExigeUnReporteAdicional() throws Exception {
        // sin requiereUbicacionAlumno: basta la coordenada del alumno que viaja en la marca
        subir("a-alumno-solo", "W-alumno-solo", false)
                .andExpect(jsonPath("$.aceptados", contains("a-alumno-solo")));
    }

    private org.springframework.test.web.servlet.ResultActions reportar(String participanteId, long eventoId,
            double latitud, double longitud) throws Exception {
        return mockMvc.perform(post("/api/sync/ubicaciones").with(token("sub-alumno", ALUMNO))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"eventoId":%d,"participanteId":"%s","latitud":%s,"longitud":%s}
                        """.formatted(eventoId, participanteId, latitud, longitud)));
    }

    private org.springframework.test.web.servlet.ResultActions subir(String uuid, String participanteId,
            boolean requiereAlumno) throws Exception {
        String json = """
                {"registros":[{"uuid":"%s","eventoId":1,"participanteId":"%s","tipoParticipante":"ESTUDIANTE",
                 "timestamp":1760539000000,"latitud":-33.5226,"longitud":-70.5984,"distanciaMetros":18.4,
                 "estadoValidacion":"VALIDO","inscritoEnSitio":true,"registradoPor":null,
                 "dispositivoId":"test-docente","requiereUbicacionAlumno":%s}]}
                """.formatted(uuid, participanteId, requiereAlumno);
        return mockMvc.perform(post("/api/sync/asistencias").with(token("sub-docente", "COORDINADOR"))
                .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk());
    }
}
