package com.backendapp.demo.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Crear o editar un evento (sesion) de un curso con su ubicacion. Se usa completo tanto en
 * POST como en PUT. {@code fechaHora} en milisegundos epoch UTC, igual que en el catalogo.
 */
public record EventoRequest(
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 150, message = "El nombre no puede superar 150 caracteres")
        String nombre,

        @NotNull(message = "La fecha y hora es obligatoria")
        @Positive(message = "La fecha y hora debe ser positiva (milisegundos epoch)")
        Long fechaHora,

        @NotNull(message = "Los cupos máximos son obligatorios")
        @Min(value = 1, message = "Los cupos máximos deben ser al menos 1")
        @Max(value = 10000, message = "Los cupos máximos no pueden superar 10000")
        Integer cuposMaximos,

        @NotNull(message = "El quórum mínimo es obligatorio")
        @Min(value = 0, message = "El quórum mínimo no puede ser negativo")
        Integer quorumMinimo,

        @NotBlank(message = "El recinto es obligatorio")
        @Size(max = 150, message = "El recinto no puede superar 150 caracteres")
        String recinto,

        @NotBlank(message = "La dirección es obligatoria")
        @Size(max = 200, message = "La dirección no puede superar 200 caracteres")
        String direccion,

        @NotNull(message = "La latitud es obligatoria")
        @DecimalMin(value = "-90", message = "La latitud debe estar entre -90 y 90")
        @DecimalMax(value = "90", message = "La latitud debe estar entre -90 y 90")
        Double latitud,

        @NotNull(message = "La longitud es obligatoria")
        @DecimalMin(value = "-180", message = "La longitud debe estar entre -180 y 180")
        @DecimalMax(value = "180", message = "La longitud debe estar entre -180 y 180")
        Double longitud,

        @NotNull(message = "El radio es obligatorio")
        @Min(value = 10, message = "El radio debe ser de al menos 10 metros")
        @Max(value = 5000, message = "El radio no puede superar 5000 metros")
        Integer radioMetros) {
}
