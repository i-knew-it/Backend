package com.example.iknewit.group;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.group.dto.GroupCreateRequest;
import com.example.iknewit.group.dto.GroupDetailResponse;
import com.example.iknewit.group.dto.GroupJoinRequest;
import com.example.iknewit.group.dto.GroupListResponse;
import com.example.iknewit.group.dto.GroupMemberResponse;
import com.example.iknewit.group.dto.GroupOwnerRequest;
import com.example.iknewit.group.dto.GroupSummaryResponse;
import com.example.iknewit.group.dto.GroupUpdateRequest;
import com.example.iknewit.group.dto.InviteCodeResponse;
import com.example.iknewit.group.dto.MyGroupResponse;
import com.example.iknewit.group.dto.MyGroupsResponse;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserService;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 스터디 그룹 기본 기능: 만들기, 내 그룹·공개 그룹 목록, 상세, 가입(공개 그룹은 바로, 비공개 그룹은 초대 코드), 탈퇴,
 * 강퇴, 방장 넘기기, 수정, 초대 코드 재발급, 삭제.
 * - 잠금 순서는 항상 사용자 행 → 그룹 행이다. 가입·만들기·탈퇴는 사용자 행을 먼저 잠가 그 사용자의 그룹 수 제한을 지키고,
 *   그룹 행을 잠가 정원과 멤버 변경을 직렬화한다. 방장 전용 작업은 그룹 행만 잠근다
 * - 없는 그룹과 남의(멤버가 아닌) 비공개 그룹은 구분하지 않고 403이다
 */
@Service
public class GroupService {

	static final int MAX_JOINED_GROUPS = 5;
	static final int MAX_OWNED_GROUPS = 3;
	static final int DEFAULT_MAX_MEMBERS = 30;
	static final int MIN_MAX_MEMBERS = 2;
	static final int MAX_MAX_MEMBERS = 50;
	// 헷갈리는 글자(0·O·1·I·L)를 뺀 대문자·숫자
	static final String INVITE_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
	static final int INVITE_CODE_LENGTH = 8;
	private static final Pattern INVITE_CODE = Pattern.compile("[" + INVITE_CODE_ALPHABET + "]{" + INVITE_CODE_LENGTH + "}");
	private static final Pattern ULID = Pattern.compile("[0-9A-HJKMNP-TV-Z]{26}");
	private static final int DEFAULT_LIMIT = 20;
	private static final int MAX_LIMIT = 50;

	private final StudyGroupRepository groupRepository;
	private final GroupMemberRepository memberRepository;
	private final GroupQueryRepository queryRepository;
	private final GroupOwnership ownership;
	private final UserRepository userRepository;
	private final UserService userService;
	private final SecureRandom random = new SecureRandom();

	public GroupService(StudyGroupRepository groupRepository, GroupMemberRepository memberRepository,
		GroupQueryRepository queryRepository, GroupOwnership ownership, UserRepository userRepository,
		UserService userService) {
		this.groupRepository = groupRepository;
		this.memberRepository = memberRepository;
		this.queryRepository = queryRepository;
		this.ownership = ownership;
		this.userRepository = userRepository;
		this.userService = userService;
	}

	// ---------- 만들기·조회 ----------

	/** 그룹을 만들고 만든 사람을 방장으로 넣는다. 만든 그룹 3개, 참여 그룹 5개를 넘을 수 없다. */
	@Transactional
	public GroupDetailResponse create(String userId, GroupCreateRequest request) {
		if (request == null) {
			throw invalid("요청 본문이 필요합니다.");
		}
		String name = name(request.name());
		String description = request.description() == null ? null
			: optionalText(request.description(), 200, "소개는 200자 이하로 입력해주세요.");
		GroupVisibility visibility = visibility(request.visibility());
		int maxMembers = request.maxMembers() == null ? DEFAULT_MAX_MEMBERS : maxMembers(request.maxMembers());

		lockActiveUser(userId);
		if (memberRepository.countByUserIdAndRole(userId, GroupRole.OWNER) >= MAX_OWNED_GROUPS) {
			throw new ApiException(ErrorCode.GROUP_CREATE_LIMIT_EXCEEDED);
		}
		if (memberRepository.countByUserId(userId) >= MAX_JOINED_GROUPS) {
			throw new ApiException(ErrorCode.GROUP_JOIN_LIMIT_EXCEEDED);
		}
		StudyGroup group = groupRepository.saveAndFlush(StudyGroup.builder()
			.name(name).description(description).visibility(visibility)
			.inviteCode(newInviteCode()).maxMembers(maxMembers).build());
		memberRepository.saveAndFlush(new GroupMember(group.getId(), userId, GroupRole.OWNER));
		return detail(group, userId);
	}

	/** 내가 참여한 그룹 (최근에 들어간 순). */
	@Transactional(readOnly = true)
	public MyGroupsResponse myGroups(String userId) {
		requireActiveUser(userId);
		List<MyGroupView> views = memberRepository.findMyGroups(userId);
		Map<String, Long> counts = activeCounts(views.stream().map(view -> view.group().getId()).toList());
		return new MyGroupsResponse(views.stream()
			.map(view -> new MyGroupResponse(view.group().getId(), view.group().getName(),
				view.group().getVisibility().name(), view.group().getNotice(),
				counts.getOrDefault(view.group().getId(), 0L), view.group().getMaxMembers(), view.role().name()))
			.toList());
	}

	/** 공개 그룹 목록 (최신순). query는 이름에 포함된 글자(대소문자 구분 없음), cursor는 이전 응답의 nextCursor. */
	@Transactional(readOnly = true)
	public GroupListResponse publicGroups(String userId, String query, String cursor, String limit) {
		requireActiveUser(userId);
		String keyword = query == null || query.strip().isEmpty() ? null : query.strip();
		if (keyword != null && (keyword.length() > 30 || keyword.indexOf('\u0000') >= 0)) {
			throw invalid("검색어는 30자 이하로 입력해주세요.");
		}
		if (cursor != null && !ULID.matcher(cursor).matches()) {
			throw invalid("cursor가 올바르지 않습니다.");
		}
		int size = limit(limit);
		List<StudyGroup> found = queryRepository.findPublic(keyword, cursor, size + 1);
		boolean hasNext = found.size() > size;
		List<StudyGroup> page = hasNext ? found.subList(0, size) : found;
		List<String> ids = page.stream().map(StudyGroup::getId).toList();
		Map<String, Long> counts = activeCounts(ids);
		Set<String> joined = memberRepository.findMyGroups(userId).stream()
			.map(view -> view.group().getId()).collect(Collectors.toSet());
		List<GroupSummaryResponse> items = page.stream()
			.map(group -> new GroupSummaryResponse(group.getId(), group.getName(), group.getDescription(),
				group.getVisibility().name(), counts.getOrDefault(group.getId(), 0L), group.getMaxMembers(),
				joined.contains(group.getId())))
			.toList();
		return new GroupListResponse(items, hasNext ? page.get(page.size() - 1).getId() : null);
	}

	/** 그룹 상세. 멤버는 전부, 멤버가 아니면 공개 그룹의 요약만 볼 수 있다(비공개 그룹은 403). */
	@Transactional(readOnly = true)
	public GroupDetailResponse get(String userId, String groupId) {
		requireActiveUser(userId);
		StudyGroup group = findGroup(groupId);
		boolean member = memberRepository.existsByGroupIdAndUserId(group.getId(), userId);
		if (!member && group.getVisibility() != GroupVisibility.PUBLIC) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}
		return detail(group, userId);
	}

	// ---------- 가입·탈퇴 ----------

	/** 공개 그룹에 바로 가입한다. 비공개 그룹은 초대 코드로만 들어올 수 있어 403. */
	@Transactional
	public GroupDetailResponse joinPublic(String userId, String groupId) {
		lockActiveUser(userId);
		StudyGroup group = lockGroup(groupId);
		if (group.getVisibility() != GroupVisibility.PUBLIC) {
			throw new ApiException(ErrorCode.FORBIDDEN, "비공개 그룹은 초대 코드로 참여할 수 있습니다.");
		}
		return join(group, userId);
	}

	/** 초대 코드로 가입한다(공개 그룹의 코드도 된다). 코드는 대소문자·앞뒤 공백을 무시한다. */
	@Transactional
	public GroupDetailResponse joinByCode(String userId, GroupJoinRequest request) {
		String code = request == null || request.inviteCode() == null ? "" : request.inviteCode().strip().toUpperCase();
		if (!INVITE_CODE.matcher(code).matches()) {
			throw new ApiException(ErrorCode.INVALID_INVITE_CODE);
		}
		lockActiveUser(userId);
		StudyGroup group = groupRepository.findByInviteCodeForUpdate(code)
			.orElseThrow(() -> new ApiException(ErrorCode.INVALID_INVITE_CODE));
		return join(group, userId);
	}

	private GroupDetailResponse join(StudyGroup group, String userId) {
		if (memberRepository.existsByGroupIdAndUserId(group.getId(), userId)) {
			throw new ApiException(ErrorCode.ALREADY_GROUP_MEMBER);
		}
		if (memberRepository.countByUserId(userId) >= MAX_JOINED_GROUPS) {
			throw new ApiException(ErrorCode.GROUP_JOIN_LIMIT_EXCEEDED);
		}
		if (memberRepository.countActiveMembers(group.getId()) >= group.getMaxMembers()) {
			throw new ApiException(ErrorCode.GROUP_FULL);
		}
		memberRepository.saveAndFlush(new GroupMember(group.getId(), userId, GroupRole.MEMBER));
		return detail(group, userId);
	}

	/**
	 * 그룹에서 나간다. 방장이 나가면 활동 중인 멤버 중 가장 먼저 가입한 사람이 방장이 되고, 그런 멤버가 없으면 그룹이 지워진다.
	 */
	@Transactional
	public void leave(String userId, String groupId) {
		lockActiveUser(userId);
		StudyGroup group = lockGroup(groupId);
		GroupMember me = memberRepository.findByGroupIdAndUserId(group.getId(), userId)
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
		if (me.isOwner() && ownership.handOverOrDelete(group.getId(), userId)) {
			return;
		}
		memberRepository.deleteMember(group.getId(), userId);
	}

	// ---------- 방장 전용 ----------

	/** 멤버를 내보낸다(방장만, 자기 자신은 안 됨). */
	@Transactional
	public void kick(String userId, String groupId, String targetUserId) {
		requireActiveUser(userId);
		StudyGroup group = lockGroup(groupId);
		requireOwner(group, userId);
		if (userId.equals(targetUserId)) {
			throw invalid("방장은 자신을 내보낼 수 없습니다. 방장을 넘긴 뒤 나가주세요.");
		}
		if (memberRepository.deleteMember(group.getId(), targetUserId) == 0) {
			throw invalid("그룹 멤버가 아닙니다.");
		}
	}

	/** 방장을 다른 멤버에게 넘긴다(방장만, 탈퇴 유예 중인 멤버에게는 넘길 수 없음). */
	@Transactional
	public GroupDetailResponse changeOwner(String userId, String groupId, GroupOwnerRequest request) {
		requireActiveUser(userId);
		StudyGroup group = lockGroup(groupId);
		requireOwner(group, userId);
		String target = request == null ? null : request.userId();
		if (target == null || target.equals(userId)) {
			throw invalid("방장을 넘길 멤버를 골라주세요.");
		}
		if (!memberRepository.existsByGroupIdAndUserId(group.getId(), target)
			|| userRepository.findByIdAndDeletedAtIsNull(target).isEmpty()) {
			throw invalid("그룹 멤버가 아닙니다.");
		}
		ownership.transfer(group.getId(), target);
		return detail(group, userId);
	}

	/** 그룹 정보를 바꾼다(방장만). 보낸 항목만 바꾸고, 정원은 지금 멤버 수보다 작게 할 수 없다. */
	@Transactional
	public GroupDetailResponse update(String userId, String groupId, GroupUpdateRequest request) {
		requireActiveUser(userId);
		StudyGroup group = lockGroup(groupId);
		requireOwner(group, userId);
		if (request == null) {
			throw invalid("요청 본문이 필요합니다.");
		}
		// 모두 검증한 뒤에 바꾼다(일부만 바뀌고 400이 나가지 않게)
		String name = request.name() == null ? null : name(request.name());
		String description = request.description() == null ? null
			: optionalText(request.description(), 200, "소개는 200자 이하로 입력해주세요.");
		GroupVisibility visibility = request.visibility() == null ? null : visibility(request.visibility());
		Integer maxMembers = request.maxMembers() == null ? null : maxMembers(request.maxMembers());
		String notice = request.notice() == null ? null
			: optionalText(request.notice(), 100, "공지는 100자 이하로 입력해주세요.");
		if (maxMembers != null && maxMembers < memberRepository.countActiveMembers(group.getId())) {
			throw invalid("정원은 지금 멤버 수보다 작게 정할 수 없습니다.");
		}

		if (name != null) {
			group.rename(name);
		}
		if (request.description() != null) {
			group.changeDescription(description);
		}
		if (visibility != null) {
			group.changeVisibility(visibility);
		}
		if (maxMembers != null) {
			group.changeMaxMembers(maxMembers);
		}
		if (request.notice() != null) {
			group.changeNotice(notice);
		}
		if (request.rankingEnabled() != null) {
			group.changeRankingEnabled(request.rankingEnabled());
		}
		groupRepository.flush();
		return detail(group, userId);
	}

	/** 초대 코드를 새로 만든다(방장만). 이전 코드는 바로 쓸 수 없다. */
	@Transactional
	public InviteCodeResponse regenerateInviteCode(String userId, String groupId) {
		requireActiveUser(userId);
		StudyGroup group = lockGroup(groupId);
		requireOwner(group, userId);
		group.changeInviteCode(newInviteCode());
		groupRepository.flush();
		return new InviteCodeResponse(group.getInviteCode());
	}

	/** 그룹을 지운다(방장만). 멤버도 함께 지워진다. */
	@Transactional
	public void delete(String userId, String groupId) {
		requireActiveUser(userId);
		StudyGroup group = lockGroup(groupId);
		requireOwner(group, userId);
		groupRepository.deleteGroup(group.getId());
	}

	// ---------- 공통 ----------

	private GroupDetailResponse detail(StudyGroup group, String userId) {
		GroupMember me = memberRepository.findByGroupIdAndUserId(group.getId(), userId).orElse(null);
		long count = memberRepository.countActiveMembers(group.getId());
		if (me == null) {
			return new GroupDetailResponse(group.getId(), group.getName(), group.getDescription(),
				group.getVisibility().name(), group.getNotice(), count, group.getMaxMembers(), group.isRankingEnabled(),
				false, null, null, null);
		}
		List<GroupMemberResponse> members = memberRepository.findActiveMemberViews(group.getId(), GroupRole.OWNER).stream()
			.map(view -> new GroupMemberResponse(view.userId(), view.nickname(),
				userService.profileImageUrlOf(view.profileImageKey()), view.role().name(), view.joinedAt()))
			.toList();
		return new GroupDetailResponse(group.getId(), group.getName(), group.getDescription(),
			group.getVisibility().name(), group.getNotice(), count, group.getMaxMembers(), group.isRankingEnabled(),
			true, me.getRole().name(), group.getInviteCode(), members);
	}

	private Map<String, Long> activeCounts(List<String> groupIds) {
		Map<String, Long> counts = new HashMap<>();
		if (groupIds.isEmpty()) {
			return counts;
		}
		for (Object[] row : memberRepository.countActiveMembersByGroupIds(groupIds)) {
			counts.put((String) row[0], (Long) row[1]);
		}
		return counts;
	}

	// 충돌 확률은 31^8(약 8.5e11) 중 하나라 거의 없지만, 있으면 다시 만든다. 그래도 겹치면(동시 생성) 유니크 제약이 막는다
	private String newInviteCode() {
		for (int attempt = 0; attempt < 5; attempt++) {
			StringBuilder code = new StringBuilder(INVITE_CODE_LENGTH);
			for (int i = 0; i < INVITE_CODE_LENGTH; i++) {
				code.append(INVITE_CODE_ALPHABET.charAt(random.nextInt(INVITE_CODE_ALPHABET.length())));
			}
			if (!groupRepository.existsByInviteCode(code.toString())) {
				return code.toString();
			}
		}
		throw new IllegalStateException("초대 코드를 만들지 못했습니다.");
	}

	private void lockActiveUser(String userId) {
		userRepository.findByIdForUpdate(userId).orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
	}

	private void requireActiveUser(String userId) {
		if (userRepository.findByIdAndDeletedAtIsNull(userId).isEmpty()) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
	}

	private StudyGroup findGroup(String groupId) {
		if (groupId == null || !ULID.matcher(groupId).matches()) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}
		return groupRepository.findById(groupId).orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
	}

	private StudyGroup lockGroup(String groupId) {
		if (groupId == null || !ULID.matcher(groupId).matches()) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}
		return groupRepository.findByIdForUpdate(groupId).orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
	}

	private void requireOwner(StudyGroup group, String userId) {
		boolean owner = memberRepository.findByGroupIdAndUserId(group.getId(), userId).map(GroupMember::isOwner)
			.orElse(false);
		if (!owner) {
			throw new ApiException(ErrorCode.FORBIDDEN, "방장만 할 수 있습니다.");
		}
	}

	private static String name(String raw) {
		String name = raw == null ? "" : raw.strip();
		if (name.length() < 2 || name.length() > 30 || name.indexOf('\u0000') >= 0) {
			throw invalid("그룹 이름은 2~30자로 입력해주세요.");
		}
		return name;
	}

	// 앞뒤 공백을 자르고 비면 null(지우기)
	private static String optionalText(String raw, int max, String message) {
		String text = raw.strip();
		if (text.length() > max || text.indexOf('\u0000') >= 0) {
			throw invalid(message);
		}
		return text.isEmpty() ? null : text;
	}

	private static GroupVisibility visibility(String raw) {
		if ("PUBLIC".equals(raw)) {
			return GroupVisibility.PUBLIC;
		}
		if ("PRIVATE".equals(raw)) {
			return GroupVisibility.PRIVATE;
		}
		throw invalid("공개 여부는 PUBLIC 또는 PRIVATE입니다.");
	}

	private static int maxMembers(int value) {
		if (value < MIN_MAX_MEMBERS || value > MAX_MAX_MEMBERS) {
			throw invalid("정원은 2~50명으로 정해주세요.");
		}
		return value;
	}

	private static int limit(String raw) {
		if (raw == null) {
			return DEFAULT_LIMIT;
		}
		try {
			int value = Integer.parseInt(raw);
			if (value >= 1 && value <= MAX_LIMIT) {
				return value;
			}
		} catch (NumberFormatException ignored) {
			// 아래에서 400
		}
		throw invalid("limit은 1~50 사이여야 합니다.");
	}

	private static ApiException invalid(String message) {
		return new ApiException(ErrorCode.VALIDATION_ERROR, message);
	}
}
