package com.example.iknewit.storage;

import java.net.URL;
import java.time.Duration;
import java.util.Optional;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** AWS S3(로컬은 S3 호환 MinIO) 구현. 버킷은 비공개이고 읽기·쓰기는 모두 Presigned URL로 한다. */
class S3ObjectStorage implements ObjectStorage {

	private final S3Client client;
	private final S3Presigner presigner;
	private final String bucket;

	S3ObjectStorage(S3Client client, S3Presigner presigner, String bucket) {
		this.client = client;
		this.presigner = presigner;
		this.bucket = bucket;
	}

	@Override
	public boolean enabled() {
		return true;
	}

	@Override
	public URL presignUpload(String key, String contentType, long contentLength, Duration ttl) {
		PutObjectRequest put = PutObjectRequest.builder()
			.bucket(bucket).key(key).contentType(contentType).contentLength(contentLength).build();
		return presigner.presignPutObject(request -> request.signatureDuration(ttl).putObjectRequest(put)).url();
	}

	@Override
	public URL presignRead(String key, Duration ttl) {
		GetObjectRequest get = GetObjectRequest.builder().bucket(bucket).key(key).build();
		return presigner.presignGetObject(request -> request.signatureDuration(ttl).getObjectRequest(get)).url();
	}

	@Override
	public Optional<StoredObject> head(String key) {
		try {
			HeadObjectResponse response = client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
			return Optional.of(new StoredObject(response.contentLength(), response.contentType()));
		} catch (NoSuchKeyException e) {
			return Optional.empty();
		} catch (S3Exception e) {
			// HEAD 요청의 "없음"은 본문이 없어 NoSuchKeyException이 아니라 상태 코드 404로만 온다
			if (e.statusCode() == 404) {
				return Optional.empty();
			}
			throw e;
		}
	}

	@Override
	public void copy(String from, String to) {
		client.copyObject(CopyObjectRequest.builder()
			.sourceBucket(bucket).sourceKey(from).destinationBucket(bucket).destinationKey(to).build());
	}

	@Override
	public void delete(String key) {
		client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
	}
}
