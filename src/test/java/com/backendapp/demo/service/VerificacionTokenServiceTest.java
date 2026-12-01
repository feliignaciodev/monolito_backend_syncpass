package com.backendapp.demo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import software.amazon.awssdk.core.exception.SdkClientException;

/** Verificacion remota del token contra Cognito (GetUser) y su cache. Cognito simulado. */
class VerificacionTokenServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-01T12:00:00Z");

    private final CognitoService cognito = mock(CognitoService.class);
    private final RelojMovil reloj = new RelojMovil(T0);

    private static Jwt token(String jti, String valor, Instant expira) {
        Jwt.Builder b = Jwt.withTokenValue(valor).header("alg", "RS256").subject("sub-1")
                .issuedAt(T0.minusSeconds(10)).expiresAt(expira);
        if (jti != null) {
            b.jti(jti);
        }
        return b.build();
    }

    @Test
    void tokenVigenteSePreguntaUnaVezYQuedaEnCacheHastaElTtl() {
        VerificacionTokenService servicio = new VerificacionTokenService(cognito, 60, reloj);
        Jwt jwt = token("jti-1", "tok-1", T0.plusSeconds(3600));
        when(cognito.tokenVigente("tok-1")).thenReturn(true);

        assertThat(servicio.vigente(jwt)).isTrue();
        reloj.avanzar(59);
        assertThat(servicio.vigente(jwt)).isTrue();
        verify(cognito, times(1)).tokenVigente("tok-1");

        reloj.avanzar(1); // vencio la cache: se vuelve a preguntar
        assertThat(servicio.vigente(jwt)).isTrue();
        verify(cognito, times(2)).tokenVigente("tok-1");
    }

    @Test
    void tokenRevocadoEnCognitoSeRechaza() {
        VerificacionTokenService servicio = new VerificacionTokenService(cognito, 60, reloj);
        when(cognito.tokenVigente("tok-rev")).thenReturn(false);

        assertThat(servicio.vigente(token("jti-rev", "tok-rev", T0.plusSeconds(3600)))).isFalse();
        assertThat(servicio.enCache()).isZero();
    }

    @Test
    void siCognitoNoRespondeElTokenSeRechaza() {
        VerificacionTokenService servicio = new VerificacionTokenService(cognito, 60, reloj);
        when(cognito.tokenVigente("tok-x")).thenThrow(SdkClientException.create("sin red"));

        assertThat(servicio.vigente(token("jti-x", "tok-x", T0.plusSeconds(3600)))).isFalse();
    }

    @Test
    void laCacheNoSuperaLaExpiracionDelToken() {
        VerificacionTokenService servicio = new VerificacionTokenService(cognito, 60, reloj);
        Jwt jwt = token("jti-2", "tok-2", T0.plusSeconds(20));
        when(cognito.tokenVigente("tok-2")).thenReturn(true);

        servicio.vigente(jwt);
        reloj.avanzar(20);
        servicio.vigente(jwt);
        verify(cognito, times(2)).tokenVigente("tok-2");
    }

    @Test
    void conCacheCeroSiemprePreguntaACognito() {
        VerificacionTokenService servicio = new VerificacionTokenService(cognito, 0, reloj);
        Jwt jwt = token("jti-3", "tok-3", T0.plusSeconds(3600));
        when(cognito.tokenVigente("tok-3")).thenReturn(true);

        servicio.vigente(jwt);
        servicio.vigente(jwt);
        verify(cognito, times(2)).tokenVigente("tok-3");
        assertThat(servicio.enCache()).isZero();
    }

    @Test
    void olvidarObligaAPreguntarDeNuevo() {
        VerificacionTokenService servicio = new VerificacionTokenService(cognito, 60, reloj);
        Jwt jwt = token("jti-4", "tok-4", T0.plusSeconds(3600));
        when(cognito.tokenVigente("tok-4")).thenReturn(true, false);

        assertThat(servicio.vigente(jwt)).isTrue();
        servicio.olvidar(jwt);
        assertThat(servicio.vigente(jwt)).isFalse();
    }

    @Test
    void sinJtiUsaElTokenComoClave() {
        VerificacionTokenService servicio = new VerificacionTokenService(cognito, 60, reloj);
        Jwt jwt = token(null, "tok-sin-jti", T0.plusSeconds(3600));
        when(cognito.tokenVigente("tok-sin-jti")).thenReturn(true);

        servicio.vigente(jwt);
        servicio.vigente(jwt);
        verify(cognito, times(1)).tokenVigente("tok-sin-jti");
        verify(cognito, never()).cerrarSesionGlobal("tok-sin-jti");
    }

    @Test
    void sesionServiceRevocaEnCognitoYOlvidaLaCache() {
        VerificacionTokenService verificacion = new VerificacionTokenService(cognito, 60, reloj);
        SesionService sesion = new SesionService(cognito, verificacion);
        Jwt jwt = token("jti-5", "tok-5", T0.plusSeconds(3600));
        when(cognito.tokenVigente("tok-5")).thenReturn(true, false);

        assertThat(verificacion.vigente(jwt)).isTrue();
        sesion.cerrarSesion(jwt);
        verify(cognito).cerrarSesionGlobal("tok-5");
        assertThat(verificacion.vigente(jwt)).isFalse();
    }

    /** Reloj que avanza a mano. */
    private static final class RelojMovil extends Clock {
        private Instant ahora;

        RelojMovil(Instant inicio) {
            this.ahora = inicio;
        }

        void avanzar(long segundos) {
            ahora = ahora.plusSeconds(segundos);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    }
}
