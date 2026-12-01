package com.backendapp.demo.config;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import com.backendapp.demo.service.VerificacionTokenService;

/**
 * Validacion del JWT en dos pasos:
 * <ol>
 * <li>Local: firma (claves publicas JWKS del User Pool), emisor, expiracion, {@code token_use=access}
 * y {@code client_id}.</li>
 * <li>Remota: solo si la local paso, se pregunta a Cognito si el token sigue vigente
 * ({@link VerificacionTokenService}).</li>
 * </ol>
 * Un token que falla cualquiera de los dos responde 401.
 */
public class ValidadorTokenCognito implements OAuth2TokenValidator<Jwt> {

    static final OAuth2Error TOKEN_REVOCADO = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
            "Cognito indica que el token no es valido (revocado, expirado o usuario desactivado)", null);

    private final OAuth2TokenValidator<Jwt> validacionLocal;
    private final VerificacionTokenService verificacionRemota;

    public ValidadorTokenCognito(OAuth2TokenValidator<Jwt> validacionLocal,
            VerificacionTokenService verificacionRemota) {
        this.validacionLocal = validacionLocal;
        this.verificacionRemota = verificacionRemota;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        OAuth2TokenValidatorResult local = validacionLocal.validate(jwt);
        if (local.hasErrors()) {
            return local;
        }
        return verificacionRemota.vigente(jwt)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(TOKEN_REVOCADO);
    }
}
