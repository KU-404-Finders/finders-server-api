package com.finders.external.push;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        prefix = "push",
        name = "enabled",
        havingValue = "true"
)
public class FirebasePushConfig {

    @Bean(destroyMethod = "delete")
    public FirebaseApp findersFirebaseApp(
            @Value("${push.firebase.project-id}") String projectId
    ) throws IOException {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalStateException(
                    "푸시 기능을 켜려면 FIREBASE_PROJECT_ID가 필요합니다."
            );
        }

        FirebaseOptions options = FirebaseOptions.builder()
                .setCredentials(GoogleCredentials.getApplicationDefault())
                .setProjectId(projectId)
                .setConnectTimeout(5000)
                .setReadTimeout(5000)
                .build();

        return FirebaseApp.initializeApp(options, "finders-push");
    }

    @Bean
    public FirebaseMessaging findersFirebaseMessaging(
            FirebaseApp findersFirebaseApp
    ) {
        return FirebaseMessaging.getInstance(findersFirebaseApp);
    }
}
