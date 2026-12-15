package com.example.iknewit.group.dto;

import java.util.List;

/** nextCursor는 마지막 항목의 groupId이고, 마지막 페이지면 null이다. */
public record GroupListResponse(List<GroupSummaryResponse> items, String nextCursor) {
}
