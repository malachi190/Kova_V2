package com.kova.shared.storage;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * {@code kova.storage.provider}: {@code r2} (Cloudflare R2, needs {@code KOVA_R2_*}) or {@code simulated}
 * (tests and CI: remembers keys in memory, every upload "exists").
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StorageProperties.class)
class StorageConfig {

    static final Duration UPLOAD_TTL = Duration.ofMinutes(10);

    @Bean
    @ConditionalOnProperty(name = "kova.storage.provider", havingValue = "r2")
    ObjectStorage r2Storage(StorageProperties p) {
        var credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create(p.accessKeyId(), p.secretAccessKey()));
        var s3Config = S3Configuration.builder().pathStyleAccessEnabled(true).build();
        S3Client client = S3Client.builder()
                .endpointOverride(URI.create(p.endpoint()))
                .region(Region.of("auto"))
                .credentialsProvider(credentials)
                .serviceConfiguration(s3Config)
                .httpClient(UrlConnectionHttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(5)).socketTimeout(Duration.ofSeconds(10)).build())
                .build();
        S3Presigner presigner = S3Presigner.builder()
                .endpointOverride(URI.create(p.endpoint()))
                .region(Region.of("auto"))
                .credentialsProvider(credentials)
                .serviceConfiguration(s3Config)
                .build();
        String publicBase = p.publicUrl().replaceAll("/+$", "");

        return new ObjectStorage() {
            @Override
            public Upload presignUpload(String key, String contentType) {
                var request = presigner.presignPutObject(b -> b.signatureDuration(UPLOAD_TTL)
                        .putObjectRequest(o -> o.bucket(p.bucket()).key(key).contentType(contentType)));
                return new Upload(key, request.url().toString(), contentType, UPLOAD_TTL);
            }

            @Override
            public Optional<StoredObject> head(String key) {
                try {
                    var head = client.headObject(b -> b.bucket(p.bucket()).key(key));
                    return Optional.of(new StoredObject(key, head.contentLength(), head.contentType()));
                } catch (NoSuchKeyException e) {
                    return Optional.empty();
                } catch (S3Exception e) {
                    if (e.statusCode() == 404) {
                        return Optional.empty();
                    }
                    throw e;
                }
            }

            @Override
            public void delete(String key) {
                client.deleteObject(b -> b.bucket(p.bucket()).key(key));
            }

            @Override
            public String publicUrl(String key) {
                return publicBase + "/" + key;
            }
        };
    }

    @Bean
    @ConditionalOnProperty(name = "kova.storage.provider", havingValue = "simulated", matchIfMissing = true)
    ObjectStorage simulatedStorage() {
        Map<String, Boolean> deleted = new ConcurrentHashMap<>();
        return new ObjectStorage() {
            @Override
            public Upload presignUpload(String key, String contentType) {
                return new Upload(key, "https://storage.simulated.kova.local/" + key, contentType, UPLOAD_TTL);
            }

            @Override
            public Optional<StoredObject> head(String key) {
                if (deleted.containsKey(key) || key.contains("missing")) {
                    return Optional.empty();
                }
                String type = key.endsWith(".png") ? "image/png" : key.endsWith(".webp") ? "image/webp" : "image/jpeg";
                return Optional.of(new StoredObject(key, 200_000, type));
            }

            @Override
            public void delete(String key) {
                deleted.put(key, true);
            }

            @Override
            public String publicUrl(String key) {
                return "https://storage.simulated.kova.local/" + key;
            }
        };
    }
}
