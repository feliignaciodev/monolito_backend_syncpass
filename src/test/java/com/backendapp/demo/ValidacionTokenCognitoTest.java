package com.backendapp.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import com.backendapp.demo.config.CognitoProperties;
import com.backendapp.demo.config.ValidadorTokenCognito;
import com.backendapp.demo.service.CognitoService;
import com.backendapp.demo.service.VerificacionTokenService;

import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.GetUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.GetUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.GlobalSignOutRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.NotAuthorizedException;

/**
 * Validacion del JWT: primero la local (firma/emisor/expiracion/token_use/client_id) y, solo si pasa,
 * la consulta a Cognito. Cliente de AWS simulado.
 */
class ValidacionTokenCognitoTest {

    private final CognitoIdentityProviderClient cliente = mock(CognitoIdentityProviderClient.class);
    private final CognitoService cognito = new CognitoService(cliente,
            new CognitoProperties("client-web", "us-east-1", "us-east-1_pool"));

    private static final Jwt JWT = Jwt.withTokenValue("tok-abc").header("alg", "RS256").subject("sub-1")
            .jti("jti-abc").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600)).build();

    private static final OAuth2TokenValidator<Jwt> LOCAL_OK = jwt -> OAuth2TokenValidatorResult.success();
    private static final OAuth2TokenValidator<Jwt> LOCAL_FALLA = jwt -> OAuth2TokenValidatorResult
            .failure(new OAuth2Error("invalid_token", "expirado", null));

    @Test
    void tokenVigenteEnCognitoPasa() {
        when(cliente.getUser(any(GetUserRequest.class))).thenReturn(GetUserResponse.builder().build());
        ValidadorTokenCognito validador = new ValidadorTokenCognito(LOCAL_OK,
                new VerificacionTokenService(cognito, 60));

        assertThat(validador.validate(JWT).hasErrors()).isFalse();
        verify(cliente).getUser(GetUserRequest.builder().accessToken("tok-abc").build());
    }

    @Test
    void tokenRevocadoEnCognitoFalla() {
        when(cliente.getUser(any(GetUserRequest.class)))
                .thenThrow(NotAuthorizedException.builder().message("Access Token has been revoked").build());
        ValidadorTokenCognito validador = new ValidadorTokenCognito(LOCAL_OK,
                new VerificacionTokenService(cognito, 60));

        OAuth2TokenValidatorResult resultado = validador.validate(JWT);
        assertThat(resultado.hasErrors()).isTrue();
        assertThat(resultado.getErrors()).extracting(OAuth2Error::getErrorCode).containsExactly("invalid_token");
    }

    @Test
    void siLaValidacionLocalFallaNoSeLlamaACognito() {
        ValidadorTokenCognito validador = new ValidadorTokenCognito(LOCAL_FALLA,
                new VerificacionTokenService(cognito, 60));

        assertThat(validador.validate(JWT).hasErrors()).isTrue();
        verify(cliente, never()).getUser(any(GetUserRequest.class));
    }

    @Test
    void cerrarSesionHaceGlobalSignOutYToleraUnTokenYaRevocado() {
        cognito.cerrarSesionGlobal("tok-abc");
        verify(cliente).globalSignOut(GlobalSignOutRequest.builder().accessToken("tok-abc").build());

        when(cliente.globalSignOut(any(GlobalSignOutRequest.class)))
                .thenThrow(NotAuthorizedException.builder().message("revocado").build());
        cognito.cerrarSesionGlobal("tok-abc"); // no lanza
    }
}
