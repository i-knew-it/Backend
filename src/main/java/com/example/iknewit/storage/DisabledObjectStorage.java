package com.example.iknewit.storage;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import java.net.URL;
import java.time.Duration;
import java.util.Optional;

/** 버킷이 설정되지 않았을 때(테스트 기본값, 저장소 없이 띄운 로컬). 쓰기 동작은 503, 읽기는 비어 있다. */
class DisabledObjectStorage implements ObjectStorage {

	@Override
	public boolean enabled() {
		return false;
	}

	@Override
	public URL presignUpload(String key, String contentType, long contentLength, Duration ttl) {
		throw new ApiException(ErrorCode.STORAGE_UNAVAILABLE);
	}

	@Override
	public URL presignRead(String key, Duration ttl) {
		return null;
	}

	@Override
	public Optional<StoredObject> head(String key) {
		throw new ApiException(ErrorCode.STORAGE_UNAVAILABLE);
	}

	@Override
	public void copy(String from, String to) {
		throw new ApiException(ErrorCode.STORAGE_UNAVAILABLE);
	}

	@Override
	public void delete(String key) {
		// 저장소가 없으면 지울 것도 없다
	}
}
