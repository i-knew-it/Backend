package com.example.iknewit.notification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserNotificationSettingRepository extends JpaRepository<UserNotificationSetting, String> {

	/**
	 * PostgreSQL이 사용자 시간대를 Java(ZoneId)와 같은 규칙으로 해석할 수 있는지. 시간대 기준은 Java이고 알림 대상 조회만
	 * PostgreSQL이 계산하므로 다음 둘은 대상에서 뺀다: (1) PostgreSQL이 모르는 이름(Asia/Calcutta 같은 옛 별칭 등)은 `at time
	 * zone`이 오류를 내서 조회 전체가 실패한다. (2) CET·EET·MET·WET은 시간대 이름이면서 시간대 약어이기도 해서
	 * `at time zone`이 약어(서머타임 없는 고정 오프셋)로 해석하므로 Java(서머타임 반영)와 현지 시각·날짜가 어긋난다(로컬
	 * postgres:16에서 2030-07-15 07:00Z가 CET은 08:00, Europe/Paris는 09:00으로 나온다). UTC·GMT도 약어와 겹치지만 서머타임이
	 * 없어 결과가 같으므로 빼지 않는다(약어와 겹치는 이름을 모두 빼면 UTC 사용자의 알림이 끊긴다).
	 */
	String ZONE_COMPATIBLE = " exists (select 1 from pg_timezone_names n where n.name = u.timezone) "
		+ "and u.timezone not in ('CET', 'EET', 'MET', 'WET')";

	/**
	 * "지금 알림을 보낼 차례인 사용자"의 조건. {@link #findDue}와 {@link #isStillDue}가 같은 조건을 쓰도록 한 곳에 둔다
	 * (두 쿼리가 어긋나면 조회에서는 대상인데 발송 직전 재확인에서는 아니거나 그 반대가 된다).
	 * 사용자 타임존의 오늘 알림 시각(현지 날짜 + notify_at을 시간대 규칙으로 바꾼 시각, scheduled_at)부터 실제 경과 시간이
	 * windowSeconds 안이며(서머타임 전환일에도 현지 시각의 차이가 아니라 실제 경과 시간으로 잰다), 오늘(사용자 타임존 기준 날짜)
	 * 아직 보내지 않았고 아직 답변하지 않았고(삭제된 답변은 답변하지 않은 것으로 본다), 토큰이 하나라도 있는 활성 사용자만이다. 이미
	 * 답변한 사용자에게는 "오늘의 질문이 도착했어요"가 쓸모없는 알림이 되므로 뺀다. 정확히 그 분만 보지 않고 일정 시간을 두는
	 * 이유는 서버 재시작·지연으로 한 번 놓쳐도 그날 알림이 사라지지 않게 하기 위해서다. 알림 시각은 항상 오늘 현지 날짜에서
	 * 만들어서 같은 현지 날짜 안의 시각만 대상이다. 시간대 해석 호환 조건은 {@link #ZONE_COMPATIBLE}이고, 이 조건이 거짓이면
	 * CASE가 NULL을 만들어 대상에서 빠진다(WHERE의 AND는 평가 순서가 보장되지 않아 별도 조건으로 두면 `at time zone` 오류가 먼저
	 * 날 수 있다). :: 캐스트는 네이티브 쿼리의 이름 있는 파라미터와 충돌해서 cast를 쓴다.
	 */
	String DUE_CONDITIONS = """
		from user_notification_settings s
		join users u on u.id = s.user_id
		cross join lateral (
		    select case when """ + ZONE_COMPATIBLE + """
		                then cast(:now as timestamptz) at time zone u.timezone end as local_ts,
		           case when """ + ZONE_COMPATIBLE + """
		                then (cast(cast(:now as timestamptz) at time zone u.timezone as date) + s.notify_at)
		                     at time zone u.timezone end as scheduled_at
		) z
		where s.enabled
		  and u.deleted_at is null
		  and u.onboarding_completed
		  and cast(:now as timestamptz) >= z.scheduled_at
		  and (cast(:now as timestamptz) - z.scheduled_at)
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
