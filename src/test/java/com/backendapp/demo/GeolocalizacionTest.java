package com.backendapp.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

import com.backendapp.demo.domain.EstadoValidacion;
import com.backendapp.demo.domain.Geolocalizacion;

/** Haversine y estado de validacion, sin Spring. */
class GeolocalizacionTest {

    @Test
    void mismaCoordenadaEstaACeroMetros() {
        assertThat(Geolocalizacion.distanciaMetros(-33.4489, -70.6693, -33.4489, -70.6693)).isZero();
    }

    @Test
    void unaMilesimaDeGradoDeLatitudSonUnos111Metros() {
        assertThat(Geolocalizacion.distanciaMetros(-33.4489, -70.6693, -33.4479, -70.6693))
                .isCloseTo(111.2, within(0.5));
    }

    @Test
    void santiagoValparaisoSonUnos100KmEnLineaRecta() {
        // Plaza de Armas de Santiago -> Plaza Sotomayor de Valparaiso
        double metros = Geolocalizacion.distanciaMetros(-33.4378, -70.6504, -33.0389, -71.6266);
        assertThat(metros / 1000).isCloseTo(101.0, within(2.0));
    }

    @Test
    void laDistanciaEsSimetrica() {
        double ida = Geolocalizacion.distanciaMetros(-33.5225, -70.5986, -33.5610, -70.5850);
        double vuelta = Geolocalizacion.distanciaMetros(-33.5610, -70.5850, -33.5225, -70.5986);
        assertThat(ida).isCloseTo(vuelta, within(1e-6));
    }

    @Test
    void elBordeDelRadioCuentaComoValido() {
        assertThat(Geolocalizacion.estado(300, 300)).isEqualTo(EstadoValidacion.VALIDO);
        assertThat(Geolocalizacion.estado(0, 300)).isEqualTo(EstadoValidacion.VALIDO);
        assertThat(Geolocalizacion.estado(300.01, 300)).isEqualTo(EstadoValidacion.FUERA_DE_RADIO);
    }
}
