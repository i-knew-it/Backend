package com.example.iknewit.group;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.notification.FcmService;
import com.example.iknewit.notification.PushSender;
import com.example.iknewit.notification.UserNotificationSetting;
import com.example.iknewit.notification.UserNotificationSettingRepository;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 콕 찌르기 알림을 보낼지 판단하는 부분만 본다(스프링 없이)
class GroupPokeNotifierTest {

	PushSender pushSender = mock(PushSender.class);
	FcmService fcmService = mock(FcmService.class);
	UserNotificationSettingRepository settings = mock(UserNotificationSettingRepository.class);
	UserRepository users = mock(UserRepository.class);
	GroupPokeNotifier notifier = new GroupPokeNotifier(pushSender, fcmService, settings, users);
	GroupPoked event = new GroupPoked("G1", "자바 스터디", "지호", "T1");

	@BeforeEach
	void activeTargetWithNotificationsOn() {
		when(pushSender.isEnabled()).thenReturn(true);
		when(users.findByIdAndDeletedAtIsNull("T1")).thenReturn(Optional.of(mock(User.class)));
		UserNotificationSetting setting = mock(UserNotificationSetting.class);
		when(setting.isEnabled()).thenReturn(true);
		when(settings.findByUserId("T1")).thenReturn(Optional.of(setting));
	}

	@Test
	void 알림을_켜_둔_활동_중인_대상에게_보낸다() {
		notifier.notify(event);
		verify(fcmService).sendToUser(eq("T1"), eq(GroupPokeNotifier.TITLE),
			eq("지호님이 '자바 스터디'에서 콕 찔렀어요. 오늘의 질문을 풀어 볼까요?"),
			eq(Map.of("type", "GROUP_POKE", "groupId", "G1")));
	}

	@Test
	void 알림을_껐거나_설정이_없으면_보내지_않는다() {
		UserNotificationSetting off = mock(UserNotificationSetting.class);
		when(settings.findByUserId("T1")).thenReturn(Optional.of(off));
		notifier.notify(event);
		when(settings.findByUserId("T1")).thenReturn(Optional.empty());
		notifier.notify(event);
		verify(fcmService, never()).sendToUser(anyString(), anyString(), anyString(), any());
	}

	@Test
	void 발송이_꺼져_있거나_대상이_탈퇴했으면_보내지_않는다() {
		when(pushSender.isEnabled()).thenReturn(false);
		notifier.notify(event);
		when(pushSender.isEnabled()).thenReturn(true);
		when(users.findByIdAndDeletedAtIsNull("T1")).thenReturn(Optional.empty());
		notifier.notify(event);
		verify(fcmService, never()).sendToUser(anyString(), anyString(), anyString(), any());
	}

	@Test
	void 발송_중_예외가_나도_밖으로_던지지_않는다() {
		when(fcmService.sendToUser(anyString(), anyString(), anyString(), any())).thenThrow(new IllegalStateException());
		notifier.notify(event);
	}
}
