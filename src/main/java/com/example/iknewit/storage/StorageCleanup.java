package com.example.iknewit.storage;

import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * DB 변경과 저장소 파일 정리를 맞춘다. 파일은 트랜잭션이 커밋된 뒤에만 지운다(롤백됐는데 파일이 먼저 사라지면 DB가
 * 없는 파일을 가리킨다). 롤백되면 이번 트랜잭션에서 새로 만든 파일을 지운다(DB가 가리키지 않는 파일이 남지 않게).
 * 저장소 호출이 실패해도 요청은 성공으로 두고 경고 로그만 남긴다(남은 파일은 사용자에게 보이지 않는다).
 */
@Component
public class StorageCleanup {

	private static final Logger log = LoggerFactory.getLogger(StorageCleanup.class);

	private final ObjectStorage storage;

	public StorageCleanup(ObjectStorage storage) {
		this.storage = storage;
	}

	/** 커밋되면 afterCommit의 key들을, 롤백되면 onRollback의 key들을 지운다. null은 건너뛴다. */
	public void register(List<String> afterCommit, List<String> onRollback) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				deleteQuietly(status == STATUS_COMMITTED ? afterCommit : onRollback);
			}
		});
	}

	private void deleteQuietly(List<String> keys) {
		for (String key : keys.stream().filter(Objects::nonNull).toList()) {
			try {
				storage.delete(key);
			} catch (RuntimeException e) {
				log.warn("저장소 파일 삭제 실패 (key={})", key, e);
			}
		}
	}
}
