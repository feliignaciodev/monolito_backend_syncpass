package com.backendapp.demo.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Coordenada enviada por el dispositivo del estudiante para un evento. */
public record ReporteUbicacionRequest(
        @NotNull Long eventoId,
        @NotBlank @Size(max = 40) String participanteId,
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitud,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitud) {
}
