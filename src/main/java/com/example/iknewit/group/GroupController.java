package com.example.iknewit.group;

import com.example.iknewit.group.dto.GroupAttendanceResponse;
import com.example.iknewit.group.dto.GroupCreateRequest;
import com.example.iknewit.group.dto.GroupFeedResponse;
import com.example.iknewit.group.dto.GroupFeedResponse.ReactionResponse;
import com.example.iknewit.group.dto.GroupDetailResponse;
import com.example.iknewit.group.dto.GroupJoinRequest;
import com.example.iknewit.group.dto.GroupListResponse;
import com.example.iknewit.group.dto.GroupRankingResponse;
import com.example.iknewit.group.dto.GroupOwnerRequest;
import com.example.iknewit.group.dto.GroupUpdateRequest;
import com.example.iknewit.group.dto.InviteCodeResponse;
import com.example.iknewit.group.dto.MyGroupsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "스터디 그룹", description = "그룹 만들기·참여·관리 (분야 선택 없음, 공개 그룹은 바로 참여, 비공개 그룹은 초대 코드)")
@RestController
@RequestMapping("/groups")
public class GroupController {

	private final GroupActivityService activityService;
	private final GroupFeedService feedService;
	private final GroupRankingService rankingService;

	private final GroupService groupService;

	public GroupController(GroupService groupService, GroupActivityService activityService,
		GroupFeedService feedService, GroupRankingService rankingService) {
		this.activityService = activityService;
		this.feedService = feedService;
		this.rankingService = rankingService;
		this.groupService = groupService;
	}

	@Operation(summary = "그룹 만들기",
		description = "name 2~30자, description 200자 이하(선택), visibility PUBLIC·PRIVATE, maxMembers 2~50(생략하면 30). "
			+ "만든 사람이 방장이 됩니다. 만든 그룹은 3개, 참여 그룹은 5개까지입니다.")
	@ApiResponse(responseCode = "201", description = "생성 성공 (그룹 상세)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR")
	@ApiResponse(responseCode = "409", description = "GROUP_CREATE_LIMIT_EXCEEDED(만든 그룹 3개) / GROUP_JOIN_LIMIT_EXCEEDED(참여 그룹 5개)")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public GroupDetailResponse create(@AuthenticationPrincipal String userId,
		@RequestBody(required = false) GroupCreateRequest request) {
		return groupService.create(userId, request);
	}

	@Operation(summary = "내 그룹 목록", description = "내가 참여한 그룹을 최근에 들어간 순으로 줍니다.")
	@GetMapping("/me")
	public MyGroupsResponse myGroups(@AuthenticationPrincipal String userId) {
		return groupService.myGroups(userId);
	}

	@Operation(summary = "공개 그룹 목록",
		description = "공개 그룹을 최신순으로 줍니다. query는 이름 검색(대소문자 구분 없음), 다음 페이지는 nextCursor를 cursor로 보냅니다.")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(검색어 30자 초과, limit 1~50 밖, 잘못된 cursor)")
	@GetMapping
	public GroupListResponse publicGroups(@AuthenticationPrincipal String userId,
		@Parameter(description = "그룹 이름 검색어") @RequestParam(required = false) String query,
		@Parameter(description = "이전 응답의 nextCursor") @RequestParam(required = false) String cursor,
		@Parameter(description = "페이지 크기 (1~50, 기본 20)") @RequestParam(required = false) String limit) {
		return groupService.publicGroups(userId, query, cursor, limit);
	}

	@Operation(summary = "그룹 간 주간 순위",
		description = "week=current(기본, 이번 주 월요일~오늘, 한국 시간)·last(지난주, 확정 전이면 finalized=false). 순위는 주간 참여율"
			+ "(멤버마다 가입한 날부터 센 칸 중 학습한 칸의 비율)이고 같으면 공동 순위입니다. 활동 중인 멤버 3명 이상이고 순위 참여를 켠 "
			+ "그룹만 들며 items는 상위 50개, myGroups는 내 그룹 전부(빠졌으면 status로 이유)입니다.")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(week가 current·last가 아님)")
	@GetMapping("/rankings")
	public GroupRankingResponse rankings(@AuthenticationPrincipal String userId,
		@Parameter(description = "current(기본) 또는 last") @RequestParam(required = false) String week) {
		return rankingService.rankings(userId, week);
	}

	@Operation(summary = "그룹 상세",
		description = "멤버는 멤버 목록·초대 코드까지 봅니다. 멤버가 아니면 공개 그룹의 요약만(joined=false, members·inviteCode는 null).")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(없는 그룹, 멤버가 아닌 비공개 그룹)")
	@GetMapping("/{groupId}")
	public GroupDetailResponse get(@AuthenticationPrincipal String userId, @PathVariable String groupId) {
		return groupService.get(userId, groupId);
	}

	@Operation(summary = "초대 코드로 참여", description = "inviteCode 8자리 (대소문자·앞뒤 공백 무시). 공개 그룹의 코드도 됩니다.")
	@ApiResponse(responseCode = "400", description = "INVALID_INVITE_CODE(형식이 틀리거나 없는 코드)")
	@ApiResponse(responseCode = "409", description = "ALREADY_GROUP_MEMBER / GROUP_FULL / GROUP_JOIN_LIMIT_EXCEEDED")
	@PostMapping("/join")
	public GroupDetailResponse joinByCode(@AuthenticationPrincipal String userId,
		@RequestBody(required = false) GroupJoinRequest request) {
		return groupService.joinByCode(userId, request);
	}

	@Operation(summary = "공개 그룹 참여")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(없는 그룹, 비공개 그룹)")
	@ApiResponse(responseCode = "409", description = "ALREADY_GROUP_MEMBER / GROUP_FULL / GROUP_JOIN_LIMIT_EXCEEDED")
	@PostMapping("/{groupId}/join")
	public GroupDetailResponse joinPublic(@AuthenticationPrincipal String userId, @PathVariable String groupId) {
		return groupService.joinPublic(userId, groupId);
	}

	@Operation(summary = "그룹 나가기",
		description = "방장이 나가면 활동 중인 멤버 중 가장 먼저 들어온 사람이 방장이 되고, 그런 멤버가 없으면 그룹이 지워집니다.")
	@ApiResponse(responseCode = "204", description = "나가기 성공")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(없는 그룹, 멤버가 아님)")
	@DeleteMapping("/{groupId}/members/me")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void leave(@AuthenticationPrincipal String userId, @PathVariable String groupId) {
		groupService.leave(userId, groupId);
	}

	@Operation(summary = "멤버 내보내기 (방장)")
	@ApiResponse(responseCode = "204", description = "내보내기 성공")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(자기 자신, 멤버가 아님)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(방장이 아님)")
	@DeleteMapping("/{groupId}/members/{memberUserId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void kick(@AuthenticationPrincipal String userId, @PathVariable String groupId,
		@PathVariable String memberUserId) {
		groupService.kick(userId, groupId, memberUserId);
	}

	@Operation(summary = "방장 넘기기 (방장)", description = "userId: 방장을 넘길 멤버")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(자기 자신, 멤버가 아님)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(방장이 아님)")
	@PatchMapping("/{groupId}/owner")
	public GroupDetailResponse changeOwner(@AuthenticationPrincipal String userId, @PathVariable String groupId,
		@RequestBody(required = false) GroupOwnerRequest request) {
		return groupService.changeOwner(userId, groupId, request);
	}

	@Operation(summary = "그룹 수정 (방장)",
		description = "보낸 항목만 바꿉니다: name, description, visibility, maxMembers, notice(공지 한 줄, 100자), rankingEnabled. "
			+ "description·notice는 빈 문자열을 보내면 지웁니다. 정원은 지금 멤버 수보다 작게 할 수 없습니다.")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(방장이 아님)")
	@PatchMapping("/{groupId}")
	public GroupDetailResponse update(@AuthenticationPrincipal String userId, @PathVariable String groupId,
		@RequestBody(required = false) GroupUpdateRequest request) {
		return groupService.update(userId, groupId, request);
	}

	@Operation(summary = "초대 코드 재발급 (방장)", description = "이전 코드는 바로 쓸 수 없게 됩니다.")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(방장이 아님)")
	@PostMapping("/{groupId}/invite-code")
	public InviteCodeResponse regenerateInviteCode(@AuthenticationPrincipal String userId,
		@PathVariable String groupId) {
		return groupService.regenerateInviteCode(userId, groupId);
	}

	@Operation(summary = "그룹 삭제 (방장)")
	@ApiResponse(responseCode = "204", description = "삭제 성공 (멤버도 함께 지워짐)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(방장이 아님)")
	@DeleteMapping("/{groupId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal String userId, @PathVariable String groupId) {
		groupService.delete(userId, groupId);
	}

	/** 출석판: 멤버별 오늘(한국 시간) 학습 여부·개인 스트릭·내가 오늘 찔렀는지, 그룹 스트릭. 멤버만. */
	@Operation(summary = "출석판·그룹 스트릭 (멤버)",
		description = "멤버별 오늘(한국 시간) 학습 완료 여부·개인 스트릭·내가 오늘 찔렀는지와, 그룹 스트릭(그날 멤버 절반 이상이 "
			+ "학습한 날의 연속, 오늘을 못 채웠으면 어제까지)을 줍니다. 멤버가 아니면 403.")
	@GetMapping("/{groupId}/attendance")
	public GroupAttendanceResponse attendance(@AuthenticationPrincipal String userId, @PathVariable String groupId) {
		return activityService.attendance(userId, groupId);
	}

	/** 콕 찌르기: 오늘 아직 학습하지 않은 같은 그룹 멤버에게 알림(같은 사람은 하루 한 번). */
	@Operation(summary = "콕 찌르기 (멤버)",
		description = "오늘(한국 시간) 아직 학습하지 않은 같은 그룹 멤버에게 푸시 알림을 보냅니다. 같은 사람은 그룹이 달라도 "
			+ "하루 한 번(409 ALREADY_POKED_TODAY), 이미 학습한 멤버는 409 POKE_TARGET_ALREADY_LEARNED, 자기 자신·멤버가 "
			+ "아닌 사람은 400. 대상이 알림을 꺼 두었으면 보내지 않지만 응답은 같은 204입니다.")
	@PostMapping("/{groupId}/members/{memberUserId}/poke")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void poke(@AuthenticationPrincipal String userId, @PathVariable String groupId,
		@PathVariable String memberUserId) {
		activityService.poke(userId, groupId, memberUserId);
	}

	@Operation(summary = "활동 피드 (멤버)",
		description = "서버가 만든 소식(LEARNED 학습 완료·STREAK_MILESTONE 개인 스트릭 달성·GROUP_STREAK_MILESTONE 그룹 스트릭 달성)을 "
			+ "최신순으로 줍니다. 30일 보관. cursor는 마지막으로 받은 feedId, limit 1~50(기본 20). 멤버가 아니면 403.")
	@GetMapping("/{groupId}/feed")
	public GroupFeedResponse feed(@AuthenticationPrincipal String userId, @PathVariable String groupId,
		@RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
		return feedService.feed(userId, groupId, cursor, limit);
	}

	@Operation(summary = "응원 리액션 켜기 (멤버)", description = "emoji: CLAP(👏)·FIRE(🔥)·MUSCLE(💪). 이미 켜져 있으면 그대로입니다.")
	@PutMapping("/{groupId}/feed/{feedId}/reactions/{emoji}")
	public ReactionResponse addReaction(@AuthenticationPrincipal String userId, @PathVariable String groupId,
		@PathVariable String feedId, @PathVariable String emoji) {
		return feedService.react(userId, groupId, feedId, emoji, true);
	}

	@Operation(summary = "응원 리액션 끄기 (멤버)", description = "이미 꺼져 있으면 그대로입니다.")
	@DeleteMapping("/{groupId}/feed/{feedId}/reactions/{emoji}")
	public ReactionResponse removeReaction(@AuthenticationPrincipal String userId, @PathVariable String groupId,
		@PathVariable String feedId, @PathVariable String emoji) {
		return feedService.react(userId, groupId, feedId, emoji, false);
	}
}
