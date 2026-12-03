package com.backendapp.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.backendapp.demo.config.CognitoProperties;
import com.backendapp.demo.service.CognitoService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminAddUserToGroupRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminDeleteUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminDisableUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminEnableUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminGetUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminGetUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminSetUserPasswordRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AuthenticationResultType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ChallengeNameType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ConfirmSignUpRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ExpiredCodeException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.GetUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.GetUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.GlobalSignOutRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.InitiateAuthRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.InitiateAuthResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.InvalidParameterException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.InvalidPasswordException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.LimitExceededException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.NotAuthorizedException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ResendConfirmationCodeRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.SignUpRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.TooManyFailedAttemptsException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserNotConfirmedException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UsernameExistsException;

/** Ramas de CognitoService que faltaban: login, sesión, perfil, alta de usuarios y errores. */
class CognitoServiceCoberturaTest {

    private static final String CLAVE_FIRMA = "clave-secreta-de-32-caracteres!!";

    private final CognitoIdentityProviderClient cognito = mock(CognitoIdentityProviderClient.class);
    private final CognitoService servicio = new CognitoService(cognito,
            new CognitoProperties("client-web", "us-east-1", "us-east-1_pool"));

    private static String tokenConClaims(JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(CLAVE_FIRMA));
        return jwt.serialize();
    }

    private static JWTClaimsSet.Builder claimsBase() {
        return new JWTClaimsSet.Builder().subject("sub-123").claim("username", "ana");
    }

    private void iniciarSesionConToken(String token) {
        when(cognito.initiateAuth(any(InitiateAuthRequest.class))).thenReturn(InitiateAuthResponse.builder()
                .authenticationResult(AuthenticationResultType.builder().accessToken(token).build())
                .build());
    }

    @Test
    void loginValidoDevuelveTokenSubUsernameYGrupos() throws Exception {
        JWTClaimsSet claims = claimsBase().claim("cognito:groups", List.of("COORDINADOR", "BENEFICIARIO")).build();
        String token = tokenConClaims(claims);
        iniciarSesionConToken(token);

        CognitoService.LoginResult resultado = servicio.login("ana", "Clave#2026");

        assertEquals(token, resultado.accessToken());
        assertEquals("sub-123", resultado.cognitoSub());
        assertEquals("ana", resultado.username());
        assertEquals(List.of("COORDINADOR", "BENEFICIARIO"), resultado.groups());
    }

    @Test
    void loginSinGruposNiUsernameUsaElUsuarioDelRequest() throws Exception {
        String token = tokenConClaims(new JWTClaimsSet.Builder().subject("sub-123").build());
        iniciarSesionConToken(token);

        CognitoService.LoginResult resultado = servicio.login("ana", "Clave#2026");

        assertEquals("ana", resultado.username());
        assertTrue(resultado.groups().isEmpty());
    }

    @Test
    void loginConDesafioPendienteResponde403() {
        when(cognito.initiateAuth(any(InitiateAuthRequest.class))).thenReturn(InitiateAuthResponse.builder()
                .challengeName(ChallengeNameType.NEW_PASSWORD_REQUIRED).build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.login("ana", "Clave#2026"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void loginConUsuarioDesactivadoResponde403() {
        when(cognito.initiateAuth(any(InitiateAuthRequest.class))).thenThrow(NotAuthorizedException.builder()
                .awsErrorDetails(AwsErrorDetails.builder().errorMessage("User is disabled").build()).build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.login("ana", "Clave#2026"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        assertEquals("Usuario desactivado", error.getReason());
    }

    @Test
    void loginConCredencialesInvalidasResponde401() {
        when(cognito.initiateAuth(any(InitiateAuthRequest.class)))
                .thenThrow(NotAuthorizedException.builder().message("Incorrect password").build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.login("ana", "mala"));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        assertEquals(CognitoService.CREDENCIALES_INVALIDAS, error.getReason());
    }

    @Test
    void loginConCuentaSinConfirmarResponde403() {
        when(cognito.initiateAuth(any(InitiateAuthRequest.class)))
                .thenThrow(UserNotConfirmedException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.login("ana", "Clave#2026"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void loginConCognitoCaidoResponde502() {
        when(cognito.initiateAuth(any(InitiateAuthRequest.class)))
                .thenThrow(SdkException.builder().message("Cognito caído").build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.login("ana", "Clave#2026"));

        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
    }

    @Test
    void loginConTokenMalformadoFalla() {
        iniciarSesionConToken("no-es-un-jwt");

        assertThrows(IllegalStateException.class, () -> servicio.login("ana", "Clave#2026"));
    }

    @Test
    void tokenVigenteDistingueTokenRevocado() {
        when(cognito.getUser(any(GetUserRequest.class))).thenReturn(GetUserResponse.builder().build())
                .thenThrow(NotAuthorizedException.builder().build());

        assertTrue(servicio.tokenVigente("t1"));
        assertFalse(servicio.tokenVigente("revocado"));
    }

    @Test
    void cerrarSesionGlobalToleraTokenRevocadoPeroNoLaCaidaDeCognito() {
        servicio.cerrarSesionGlobal("t1");
        verify(cognito).globalSignOut(any(GlobalSignOutRequest.class));

        when(cognito.globalSignOut(any(GlobalSignOutRequest.class)))
                .thenThrow(NotAuthorizedException.builder().build());
        servicio.cerrarSesionGlobal("t2");

        when(cognito.globalSignOut(any(GlobalSignOutRequest.class)))
                .thenThrow(SdkException.builder().message("caído").build());
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.cerrarSesionGlobal("t3"));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
    }

    @Test
    void obtenerPerfilLeeNombreYEmailYUsaUsernameSiFallaCognito() {
        when(cognito.adminGetUser(any(AdminGetUserRequest.class))).thenReturn(AdminGetUserResponse.builder()
                .userAttributes(
                        AttributeType.builder().name("name").value("Ana").build(),
                        AttributeType.builder().name("email").value("ana@test.cl").build())
                .build())
                .thenThrow(SdkException.builder().message("caído").build());

        CognitoService.Perfil perfil = servicio.obtenerPerfil("ana");
        assertEquals("Ana", perfil.nombre());
        assertEquals("ana@test.cl", perfil.email());

        CognitoService.Perfil respaldo = servicio.obtenerPerfil("fallo");
        assertEquals("fallo", respaldo.nombre());
        assertNull(respaldo.email());
    }

    @Test
    void createUserCreaConContrasenaPermanenteGrupoYSub() {
        when(cognito.adminCreateUser(any(AdminCreateUserRequest.class))).thenReturn(AdminCreateUserResponse.builder()
                .user(UserType.builder().attributes(
                        AttributeType.builder().name("sub").value("sub-new").build()).build())
                .build());

        assertEquals("sub-new", servicio.createUser("nuevo", "nuevo@test.cl", "Nuevo", "BENEFICIARIO", "Clave#2026"));
        verify(cognito).adminSetUserPassword(any(AdminSetUserPasswordRequest.class));
        verify(cognito).adminAddUserToGroup(any(AdminAddUserToGroupRequest.class));
    }

    @Test
    void createUserSinSubEliminaLaCuenta() {
        when(cognito.adminCreateUser(any(AdminCreateUserRequest.class))).thenReturn(AdminCreateUserResponse.builder()
                .user(UserType.builder().attributes(List.of()).build()).build());

        assertThrows(IllegalStateException.class,
                () -> servicio.createUser("sin-sub", null, "Sin Sub", "VOLUNTARIO", "Clave#2026"));
        verify(cognito).adminDeleteUser(any(AdminDeleteUserRequest.class));
    }

    @Test
    void createUserConContrasenaInvalidaResponde400YCompensa() {
        when(cognito.adminCreateUser(any(AdminCreateUserRequest.class))).thenReturn(AdminCreateUserResponse.builder()
                .user(UserType.builder().attributes(
                        AttributeType.builder().name("sub").value("sub-new").build()).build()).build());
        when(cognito.adminSetUserPassword(any(AdminSetUserPasswordRequest.class)))
                .thenThrow(InvalidPasswordException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.createUser("nuevo", "nuevo@test.cl", "Nuevo", "BENEFICIARIO", "mala"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(cognito).adminDeleteUser(any(AdminDeleteUserRequest.class));
    }

    @Test
    void createUserConUsuarioExistenteResponde409() {
        when(cognito.adminCreateUser(any(AdminCreateUserRequest.class)))
                .thenThrow(UsernameExistsException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.createUser("viejo", null, "Viejo", "VOLUNTARIO", "Clave#2026"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void registrarConContrasenaInvalidaResponde400() {
        when(cognito.signUp(any(SignUpRequest.class))).thenThrow(InvalidPasswordException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.registrar("ana@test.cl", "Ana", "+56912345678", "BENEFICIARIO", "mala"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void registrarConDatosInvalidosResponde400() {
        when(cognito.signUp(any(SignUpRequest.class))).thenThrow(InvalidParameterException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.registrar("ana@test.cl", "Ana", "+56912345678", "BENEFICIARIO", "Clave#2026"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void registrarConDemasiadosIntentosResponde429() {
        when(cognito.signUp(any(SignUpRequest.class))).thenThrow(LimitExceededException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.registrar("ana@test.cl", "Ana", "+56912345678", "BENEFICIARIO", "Clave#2026"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatusCode());
    }

    @Test
    void registrarConCognitoCaidoResponde502() {
        when(cognito.signUp(any(SignUpRequest.class)))
                .thenThrow(SdkException.builder().message("caído").build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.registrar("ana@test.cl", "Ana", "+56912345678", "BENEFICIARIO", "Clave#2026"));

        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
    }

    @Test
    void confirmarRegistroConCodigoExpiradoResponde400() {
        when(cognito.confirmSignUp(any(ConfirmSignUpRequest.class)))
                .thenThrow(ExpiredCodeException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.confirmarRegistro("ana@test.cl", "000000"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void confirmarRegistroYaConfirmadoResponde409() {
        when(cognito.confirmSignUp(any(ConfirmSignUpRequest.class)))
                .thenThrow(NotAuthorizedException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.confirmarRegistro("ana@test.cl", "000000"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void confirmarRegistroConDemasiadosIntentosResponde429() {
        when(cognito.confirmSignUp(any(ConfirmSignUpRequest.class)))
                .thenThrow(TooManyFailedAttemptsException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.confirmarRegistro("ana@test.cl", "000000"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatusCode());
    }

    @Test
    void reenviarCodigoConCuentaConfirmadaResponde409() {
        when(cognito.resendConfirmationCode(any(ResendConfirmationCodeRequest.class)))
                .thenThrow(InvalidParameterException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.reenviarCodigo("ana@test.cl"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void reenviarCodigoConDemasiadosIntentosResponde429() {
        when(cognito.resendConfirmationCode(any(ResendConfirmationCodeRequest.class)))
                .thenThrow(LimitExceededException.builder().build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.reenviarCodigo("ana@test.cl"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatusCode());
    }

    @Test
    void setActivoHabilitaYDeshabilita() {
        servicio.setActivo("ana", true);
        verify(cognito).adminEnableUser(any(AdminEnableUserRequest.class));

        servicio.setActivo("ana", false);
        verify(cognito).adminDisableUser(any(AdminDisableUserRequest.class));
    }

    @Test
    void setActivoConCognitoCaidoResponde502() {
        when(cognito.adminDisableUser(any(AdminDisableUserRequest.class)))
                .thenThrow(SdkException.builder().message("caído").build());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.setActivo("ana", false));

        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
    }
}
