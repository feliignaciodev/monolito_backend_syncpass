package com.backendapp.demo.config;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;

@Configuration
@EnableConfigurationProperties(FcmProperties.class)
public class FcmConfiguration {

    public FcmConfiguration(FcmProperties properties, Environment environment) throws IOException {
        // 1) Intentar leer credenciales desde variable de entorno (base64 o JSON crudo)
        String credsEnv = environment.getProperty("FCM_CREDENTIALS_JSON");
        if (credsEnv != null && !credsEnv.isBlank()) {
            if (FirebaseApp.getApps().isEmpty()) {
                try {
                    byte[] bytes = decodificar(credsEnv);
                    FirebaseOptions options = FirebaseOptions.builder()
                        .setCredentials(GoogleCredentials.fromStream(new ByteArrayInputStream(bytes)))
                        .setProjectId(properties.projectId())
                        .build();
                    FirebaseApp.initializeApp(options);
                } catch (IOException e) {
                    // FCM no configurado correctamente; se sigue sin notificaciones
                }
            }
            return;
        }

        // 2) Fallback: leer desde archivo (desarrollo local)
        if (properties.credentialsPath() == null || properties.credentialsPath().isBlank()) {
            // FCM no configurado, se puede usar en modo desarrollo sin notificaciones
            return;
        }

        if (FirebaseApp.getApps().isEmpty()) {
            try (var is = new FileInputStream(properties.credentialsPath())) {
                FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(is))
                    .setProjectId(properties.projectId())
                    .build();
                FirebaseApp.initializeApp(options);
            }
        }
    }

    /** Decodifica base64 o JSON crudo. */
    private static byte[] decodificar(String valor) {
        String trimmed = valor.trim();
        if (trimmed.startsWith("{")) {
            return trimmed.getBytes(StandardCharsets.UTF_8);
        }
        try {
            return Base64.getDecoder().decode(trimmed);
        } catch (IllegalArgumentException e) {
            return trimmed.getBytes(StandardCharsets.UTF_8);
        }
    }
}

