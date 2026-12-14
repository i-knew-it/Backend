package com.example.iknewit.storage;

import java.net.URL;
import java.time.Duration;
import java.util.Optional;

/**
 * 파일 저장소(프로필 이미지). 구현은 S3(로컬은 S3 호환 MinIO) 하나이고, 버킷 설정이 없으면 꺼진 구현을 쓴다.
 * 테스트는 이 인터페이스를 가짜로 바꿔서 검증한다(FCM의 PushSender와 같은 방식).
 */
public interface ObjectStorage {

	/** 저장소를 쓸 수 있는지. 꺼져 있으면 이미지 API는 503이고 이미지 주소는 null이다. */
	boolean enabled();

	/**
	 * 브라우저가 key에 직접 올릴 수 있는 업로드 주소(Presigned PUT). contentType과 contentLength를 서명에 넣어
	 * 다른 형식·크기로는 올릴 수 없게 한다.
	 */
	URL presignUpload(String key, String contentType, long contentLength, Duration ttl);

	/** key를 읽을 수 있는 주소(Presigned GET). 버킷은 비공개다. */
	URL presignRead(String key, Duration ttl);

	/** key의 크기·형식. 없으면 빈 값. */
	Optional<StoredObject> head(String key);

	/** from을 to로 복사한다(확인된 업로드를 정식 경로로 옮길 때). */
	void copy(String from, String to);

	/** key를 지운다. 없어도 예외가 아니다. */
	void delete(String key);

	record StoredObject(long size, String contentType) {
	}
}
