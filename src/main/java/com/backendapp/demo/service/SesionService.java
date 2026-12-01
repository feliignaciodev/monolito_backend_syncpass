package com.backendapp.demo.service;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

/**
 * Cierre de sesion: revoca en Cognito todos los tokens del usuario ({@code GlobalSignOut}) y olvida
 * la verificacion en cache, de modo que el mismo token se rechace (401) desde la siguiente peticion.
 */
@Service
public class SesionService {

    private final CognitoService cognitoService;
    private final VerificacionTokenService verificacionTokenService;

    public SesionService(CognitoService cognitoService, VerificacionTokenService verificacionTokenService) {
        this.cognitoService = cognitoService;
        this.verificacionTokenService = verificacionTokenService;
    }

    public void cerrarSesion(Jwt jwt) {
        cognitoService.cerrarSesionGlobal(jwt.getTokenValue());
        verificacionTokenService.olvidar(jwt);
    }
}
