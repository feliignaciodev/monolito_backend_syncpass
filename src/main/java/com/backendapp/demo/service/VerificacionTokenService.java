package com.backendapp.demo.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.core.exception.SdkException;

/**
 * Verificacion remota de cada access token contra Cognito ({@code GetUser}), ademas de la validacion
 * local de firma, emisor y expiracion. Asi un token revocado (cierre de sesion global) o de un usuario
 * desactivado se rechaza aunque su firma siga siendo valida.
 *
 * <p>Para no llamar a Cognito en cada peticion, el resultado positivo se recuerda por
 * {@code syncpass.seguridad.cache-validacion-cognito-segundos} (60 s por defecto; 0 = preguntar
 * siempre), nunca mas alla de la expiracion del token. Si Cognito no responde, el token se rechaza
 * (falla cerrada).
 */
@Service
public class VerificacionTokenService {

    private static final Logger log = LoggerFactory.getLogger(VerificacionTokenService.class);

    /** Limpia los vencidos al superar este tamano, para que la cache no crezca sin limite. */
    static final int MAXIMO_EN_CACHE = 10_000;

    private final CognitoService cognitoService;
    private final long cacheSegundos;
    private final Clock reloj;

    /** Token (por su jti) → instante hasta el que se considera vigente sin volver a preguntar. */
    private final Map<String, Instant> vigentes = new ConcurrentHashMap<>();

    @Autowired
    public VerificacionTokenService(CognitoService cognitoService,
            @Value("${syncpass.seguridad.cache-validacion-cognito-segundos:60}") long cacheSegundos) {
        this(cognitoService, cacheSegundos, Clock.systemUTC());
    }

    VerificacionTokenService(CognitoService cognitoService, long cacheSegundos, Clock reloj) {
        this.cognitoService = cognitoService;
        this.cacheSegundos = Math.max(0, cacheSegundos);
        this.reloj = reloj;
    }

    /** true si Cognito confirma que el token sigue vigente (o lo confirmo hace menos de la cache). */
    public boolean vigente(Jwt jwt) {
        Instant ahora = reloj.instant();
        String clave = clave(jwt);
        Instant hasta = vigentes.get(clave);
        if (hasta != null && ahora.isBefore(hasta)) {
            return true;
        }
        boolean vigente;
        try {
            vigente = cognitoService.tokenVigente(jwt.getTokenValue());
        } catch (SdkException e) {
            log.warn("Cognito no respondio al verificar un token; se rechaza: {}", e.getMessage());
            return false;
        }
        if (!vigente) {
            vigentes.remove(clave);
            return false;
        }
        recordar(clave, ahora, jwt.getExpiresAt());
        return true;
    }

    /** Olvida el token (tras cerrar sesion), para que la siguiente peticion vuelva a preguntar a Cognito. */
    public void olvidar(Jwt jwt) {
        vigentes.remove(clave(jwt));
    }

    int enCache() {
        return vigentes.size();
    }

    private void recordar(String clave, Instant ahora, Instant expiracion) {
        if (cacheSegundos == 0) {
            return;
        }
        Instant hasta = ahora.plusSeconds(cacheSegundos);
        if (expiracion != null && expiracion.isBefore(hasta)) {
            hasta = expiracion;
        }
        if (vigentes.size() >= MAXIMO_EN_CACHE) {
            vigentes.values().removeIf(instante -> !ahora.isBefore(instante));
        }
        vigentes.put(clave, hasta);
    }

    /** Los access tokens de Cognito traen jti; si faltara, se usa el token completo. */
    private static String clave(Jwt jwt) {
        return jwt.getId() != null ? jwt.getId() : jwt.getTokenValue();
    }
}
