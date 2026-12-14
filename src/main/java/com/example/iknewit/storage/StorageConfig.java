package com.example.iknewit.storage;

import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * 저장소 연결. 로컬은 endpoint(MinIO 주소)와 고정 키를 주고 경로 방식(http://host/bucket/key)을 쓴다.
 * 운영은 endpoint·키를 비워 두면 AWS S3와 기본 자격 증명(EC2 역할 등)을 쓴다. 키를 코드나 저장소에 넣지 않는다.
 */
@Configuration
public class StorageConfig {

	private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

	@Bean
	ObjectStorage objectStorage(@Value("${storage.bucket:}") String bucket,
		@Value("${storage.endpoint:}") String endpoint,
		@Value("${storage.region:ap-northeast-2}") String region,
		@Value("${storage.access-key:}") String accessKey,
		@Value("${storage.secret-key:}") String secretKey) {
		if (bucket == null || bucket.isBlank()) {
			log.warn("storage.bucket이 설정되지 않아 프로필 이미지 저장소가 꺼져 있습니다.");
			return new DisabledObjectStorage();
		}
		AwsCredentialsProvider credentials = accessKey.isBlank() || secretKey.isBlank()
			? DefaultCredentialsProvider.builder().build()
			: StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
		// MinIO는 버킷을 호스트 이름이 아니라 경로에 넣는 방식만 지원한다
		S3Configuration pathStyle = S3Configuration.builder().pathStyleAccessEnabled(!endpoint.isBlank()).build();
		S3ClientBuilder client = S3Client.builder().region(Region.of(region)).credentialsProvider(credentials)
			.serviceConfiguration(pathStyle);
		S3Presigner.Builder presigner = S3Presigner.builder().region(Region.of(region)).credentialsProvider(credentials)
			.serviceConfiguration(pathStyle);
		if (!endpoint.isBlank()) {
			client.endpointOverride(URI.create(endpoint));
			presigner.endpointOverride(URI.create(endpoint));
		}
		return new S3ObjectStorage(client.build(), presigner.build(), bucket);
	}
}
