package com.backendapp.demo.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.util.StringUtils;

import com.backendapp.demo.domain.Rol;

import jakarta.servlet.http.HttpServletResponse;

@Configuration
public class SecurityConfiguration {

	@Bean
	org.springframework.web.cors.CorsConfigurationSource corsConfigurationSource() {
		String origins = System.getenv().getOrDefault("CORS_ALLOWED_ORIGINS",
				"http://localhost:5173,http://localhost:3000");
		org.springframework.web.cors.CorsConfiguration configuration = new org.springframework.web.cors.CorsConfiguration();
		for (String origin : origins.split(",")) {
			String trimmed = origin.trim();
			if (!trimmed.isEmpty()) {
				configuration.addAllowedOrigin(trimmed);
			}
		}
		configuration.addAllowedMethod("*");
		configuration.addAllowedHeader("*");
		configuration.setAllowCredentials(true);
		configuration.setMaxAge(3600L);
		org.springframework.web.cors.UrlBasedCorsConfigurationSource source =
				new org.springframework.web.cors.UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);
		return source;
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http,
			Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter) throws Exception {
		return http
				.cors(cors -> cors.configurationSource(corsConfigurationSource()))
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(authorize -> authorize
						.requestMatchers("/actuator/health", "/api/health").permitAll()
						.requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/registro",
								"/api/auth/registro/confirmar", "/api/auth/registro/reenviar-codigo").permitAll()
 					.requestMatchers("/api/usuarios/**").hasRole(Rol.ADMINISTRADOR)
  				.requestMatchers(HttpMethod.POST, "/api/notifications/manual").hasRole(Rol.ADMINISTRADOR)
  					.requestMatchers(HttpMethod.GET, "/api/notifications/historial").hasRole(Rol.ADMINISTRADOR)
						// Portada publica de la web: solo los ultimos cursos activos, sin datos personales
						.requestMatchers(HttpMethod.GET, "/api/cursos/recientes").permitAll()
  					.requestMatchers(HttpMethod.POST, "/api/cursos", "/api/cursos/*/eventos")
  							.hasAnyRole(Rol.ADMINISTRADOR, Rol.COORDINADOR)
  					.requestMatchers(HttpMethod.PUT, "/api/cursos/**").hasAnyRole(Rol.ADMINISTRADOR, Rol.COORDINADOR)
  					.requestMatchers(HttpMethod.PATCH, "/api/cursos/**").hasAnyRole(Rol.ADMINISTRADOR, Rol.COORDINADOR)
 					.requestMatchers("/api/eventos/*/metricas", "/api/reportes/**")
 							.hasAnyRole(Rol.COORDINADOR, Rol.ADMINISTRADOR)
 					.anyRequest().authenticated())
				.oauth2ResourceServer(resourceServer -> resourceServer
						.authenticationEntryPoint(entradaNoAutenticada())
						.accessDeniedHandler(accesoDenegado())
						.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint(entradaNoAutenticada())
						.accessDeniedHandler(accesoDenegado()))
				.httpBasic(basic -> basic.disable())
				.formLogin(form -> form.disable())
				.build();
	}

	@Bean
	Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(jwt -> {
			Object groupsClaim = jwt.getClaims().get("cognito:groups");
			if (!(groupsClaim instanceof Collection<?> groups)) {
				return List.of();
			}

			return groups.stream()
					.filter(String.class::isInstance)
					.map(String.class::cast)
					.<GrantedAuthority>map(group -> new SimpleGrantedAuthority("ROLE_" + group))
					.toList();
		});
		return converter;
	}

	@Bean
	JwtDecoder jwtDecoder(CognitoProperties cognitoProperties,
			org.springframework.core.env.Environment environment,
			com.backendapp.demo.service.VerificacionTokenService verificacionTokenService) {
		String issuer = environment.getRequiredProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri");
		// Sin esto la API arranca igual, pero rechaza todo token como "expirado" y el login responde 502
		if (!StringUtils.hasText(cognitoProperties.clientId()) || !StringUtils.hasText(cognitoProperties.userPoolId())) {
			throw new IllegalStateException("Faltan las variables COGNITO_CLIENT_ID y/o COGNITO_USER_POOL_ID");
		}
		if (!issuer.endsWith("/" + cognitoProperties.userPoolId())) {
			throw new IllegalStateException("COGNITO_ISSUER (" + issuer + ") no corresponde a COGNITO_USER_POOL_ID ("
					+ cognitoProperties.userPoolId() + ")");
		}
		NimbusJwtDecoder decoder = NimbusJwtDecoder
				.withJwkSetUri(issuer + "/.well-known/jwks.json")
				.build();

		OAuth2TokenValidator<Jwt> issuerAndTimestampValidator = JwtValidators.createDefaultWithIssuer(issuer);
		OAuth2TokenValidator<Jwt> accessTokenValidator = new JwtClaimValidator<>("token_use", "access"::equals);
		OAuth2TokenValidator<Jwt> clientIdValidator = new JwtClaimValidator<>("client_id",
				cognitoProperties.clientId()::equals);
		// 1) Validacion local (la firma ya la verifico el decoder con las claves JWKS de Cognito)
		OAuth2TokenValidator<Jwt> validacionLocal = new DelegatingOAuth2TokenValidator<>(
				issuerAndTimestampValidator, accessTokenValidator, clientIdValidator);
		// 2) Si pasa, se pregunta a Cognito si el token sigue vigente (GetUser)
		decoder.setJwtValidator(new ValidadorTokenCognito(validacionLocal, verificacionTokenService));
		return decoder;
	}

	/** 401 con el formato de error del contrato; la app cierra la sesion al recibirlo. */
	private static AuthenticationEntryPoint entradaNoAutenticada() {
		return (request, response, exception) -> {
			String mensaje = request.getHeader(HttpHeaders.AUTHORIZATION) == null
					? "Falta el token de autenticación (Authorization: Bearer <token>)"
					: "Token inválido o expirado, inicie sesión nuevamente";
			response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
			escribirError(response, HttpStatus.UNAUTHORIZED, mensaje);
		};
	}

	private static AccessDeniedHandler accesoDenegado() {
		return (request, response, exception) -> {
			String uri = request.getRequestURI();
			// Usuarios y notificaciones solo los gestiona ADMINISTRADOR; cursos y sus eventos, metricas y
			// reportes, COORDINADOR o mas
			String rol = uri.startsWith("/api/usuarios") || uri.startsWith("/api/notifications")
					? Rol.ADMINISTRADOR : Rol.COORDINADOR;
			escribirError(response, HttpStatus.FORBIDDEN, "Acceso restringido: se requiere rol " + rol);
		};
	}

	private static void escribirError(HttpServletResponse response, HttpStatus estado, String mensaje)
			throws IOException {
		response.setStatus(estado.value());
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		String json = "{\"error\":\"" + mensaje.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
		response.getWriter().write(json);
	}
}
