package com.example.iknewit.notification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserNotificationSettingRepository extends JpaRepository<UserNotificationSetting, String> {

	/**
	 * "지금 알림을 보낼 차례인 사용자"의 조건. {@link #findDue}와 {@link #isStillDue}가 같은 조건을 쓰도록 한 곳에 둔다
	 * (두 쿼리가 어긋나면 조회에서는 대상인데 발송 직전 재확인에서는 아니거나 그 반대가 된다).
	 * 사용자 타임존의 현재 시각이 알림 시각 이상이고 그로부터 windowSeconds 안이며, 오늘(사용자 타임존 기준 날짜) 아직 보내지
	 * 않았고 아직 답변하지 않았고(삭제된 답변은 답변하지 않은 것으로 본다), 토큰이 하나라도 있는 활성 사용자만이다. 이미
	 * 답변한 사용자에게는 "오늘의 질문이 도착했어요"가 쓸모없는 알림이 되므로 뺀다. 정확히 그 분만 보지 않고 일정 시간을 두는
	 * 이유는 서버 재시작·지연으로 한 번 놓쳐도 그날 알림이 사라지지 않게 하기 위해서다. 시각은 같은 날 안에서만 비교한다(알림
	 * 시각 이후의 시간 차가 윈도우보다 작을 때). 시간대 기준은 Java(ZoneId)이고 여기만 PostgreSQL이 계산하므로, PostgreSQL이 모르는
	 * 시간대(Asia/Calcutta 같은 옛 별칭 등)의 사용자는 조회 전체를 실패시키지 않도록 CASE로 막아 NULL로 만들어 대상에서 뺀다
	 * (WHERE의 AND는 평가 순서가 보장되지 않아 exists를 별도 조건으로 두면 안 된다). :: 캐스트는 네이티브 쿼리의 이름 있는 파라미터와 충돌해서 cast를 쓴다.
	 */
	String DUE_CONDITIONS = """
		from user_notification_settings s
		join users u on u.id = s.user_id
		cross join lateral (
		    select case when exists (select 1 from pg_timezone_names n where n.name = u.timezone)
		                then cast(:now as timestamptz) at time zone u.timezone end as local_ts
		) z
		where s.enabled
		  and u.deleted_at is null
		  and u.onboarding_completed
		  and cast(z.local_ts as time) >= s.notify_at
		  and (cast(z.local_ts as time) - s.notify_at)
		      < (cast(:windowSeconds as double precision) * interval '1 second')
		  and exists (select 1 from user_fcm_tokens t where t.user_id = u.id)
		  and not exists (select 1 from answers a
		                  where a.user_id = u.id
		                    and a.deleted_at is null
		                    and a.answered_date = cast(z.local_ts as date))
		  and not exists (select 1 from notification_logs l
		                  where l.user_id = u.id
		                    and l.sent_date = cast(z.local_ts as date))
		""";

	Optional<UserNotificationSetting> findByUserId(String userId);

	/**
	 * 알림 대상. 결과는 user_id 순이고 afterUserId 다음부터 pageSize명씩 읽는다(커서 방식): 실패하거나 건너뛴 사용자가 앞에
	 * 계속 남아도 뒤의 사용자까지 한 주기 안에 모두 시도하기 위해서다.
	 */
	@Query(value = "select s.user_id as userId, u.timezone as timezone " + DUE_CONDITIONS + """
		  and s.user_id > :afterUserId
		order by s.user_id
		limit :pageSize
		""", nativeQuery = true)
	List<NotificationTarget> findDue(@Param("now") Instant now, @Param("windowSeconds") double windowSeconds,
		@Param("afterUserId") String afterUserId, @Param("pageSize") int pageSize);

	/**
	 * 발송 직전 재확인. {@link #findDue}로 읽은 뒤 발송까지 사이(앞 사용자들의 FCM 호출이 걸린 시간)에 사용자가 답변하거나
	 * 알림을 끄거나 탈퇴했으면 false다.
	 */
	@Query(value = "select exists (select 1 " + DUE_CONDITIONS + "  and s.user_id = :userId)", nativeQuery = true)
	boolean isStillDue(@Param("userId") String userId, @Param("now") Instant now,
		@Param("windowSeconds") double windowSeconds);
}
