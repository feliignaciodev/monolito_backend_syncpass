package com.backendapp.demo.domain;

/**
 * Calculos de ubicacion para validar la asistencia contra el recinto del evento.
 * El servidor es la fuente de verdad: recalcula la distancia y el estado con las coordenadas
 * informadas por el telefono, sin confiar en lo que este haya calculado.
 */
public final class Geolocalizacion {

    /** Radio medio de la Tierra en metros (el mismo que usa la app movil). */
    static final double RADIO_TIERRA_METROS = 6_371_000d;

    private Geolocalizacion() {
    }

    /** Distancia en metros entre dos coordenadas (formula de Haversine). */
    public static double distanciaMetros(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * RADIO_TIERRA_METROS * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /** VALIDO si la distancia no supera el radio del evento; si no, FUERA_DE_RADIO. */
    public static EstadoValidacion estado(double distanciaMetros, int radioMetros) {
        return distanciaMetros <= radioMetros ? EstadoValidacion.VALIDO : EstadoValidacion.FUERA_DE_RADIO;
    }
}
