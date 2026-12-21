package com.example.iknewit.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.notification.PushSender;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

// 등록된 모든 컨트롤러 경로를 훑어서 "공개 경로가 아니면 인증이 필요하다"를 한 번에 확인한다. 개별 API 테스트가 있어도
// 새 엔드포인트가 실수로 공개되거나 인증 설정에서 빠지는 것은 이 테스트가 잡는다. 요청이 컨트롤러에 닿기 전에 필터에서 거절되므로
// 본문·경로 변수 값은 의미가 없고 DB에 아무것도 쓰지 않는다.
// NotificationApiTest 등과 같은 구성(가짜 PushSender, 같은 속성)이라 스프링 컨텍스트를 공유한다
@SpringBootTest(properties = {"spring.datasource.hikari.maximum-pool-size=5", "spring.datasource.hikari.minimum-idle=1"})
@AutoConfigureMockMvc
class EndpointAuthenticationTest {

	// 인증 없이 열려 있는 경로(SecurityConfig.PUBLIC_PATHS와 같은 범위). 문서·에러 경로는 프레임워크가 등록한다
	private static final List<String> FRAMEWORK_PUBLIC_PREFIXES = List.of("/error", "/swagger-ui", "/v3/api-docs");

	// 우리 컨트롤러 중 인증 없이 열려 있어야 하는 엔드포인트 전부. 새 공개 엔드포인트를 만들면 이 목록을 고쳐야 테스트가 통과하므로
	// 공개할지 여부를 리뷰에서 의식적으로 확인하게 된다
	private static final Set<String> EXPECTED_PUBLIC = Set.of(
		"POST /auth/signup",
		"GET /auth/nickname/check",
		"POST /auth/login",
		"POST /auth/token/refresh",
		"POST /auth/logout",
		"POST /auth/password/forgot",
		"POST /auth/password/reset",
		"POST /auth/account/restore/code",
		"POST /auth/account/restore",
		"POST /auth/verify-email/code",
		"POST /auth/verify-email",
		"GET /health");

	@Autowired
	MockMvc mockMvc;
	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping handlerMapping;
	@MockitoBean
	PushSender pushSender;

	private record Endpoint(String method, String path) {
		String label() {
			return method + " " + path;
		}

		boolean isPublicPath() {
			return path.startsWith("/auth/") || path.equals("/health");
		}
	}

	// 경로 변수는 아무 값으로 채운다(인증이 먼저 거절하므로 값은 쓰이지 않는다). 메서드를 정하지 않은 매핑은 만들지 않는다
	private List<Endpoint> endpoints() {
		List<Endpoint> result = new ArrayList<>();
		for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
			RequestMappingInfo info = entry.getKey();
			if (info.getPathPatternsCondition() == null) {
				continue;
			}
			for (String pattern : info.getPathPatternsCondition().getPatternValues()) {
				if (FRAMEWORK_PUBLIC_PREFIXES.stream().anyMatch(pattern::startsWith)) {
					continue;
				}
				for (RequestMethod method : info.getMethodsCondition().getMethods()) {
					result.add(new Endpoint(method.name(), pattern.replaceAll("\\{[^/}]+}", "x")));
				}
			}
		}
		return result;
	}

	@Test
	void 공개_경로가_아닌_모든_엔드포인트는_토큰이_없으면_401이다() throws Exception {
		List<Endpoint> protectedEndpoints = endpoints().stream().filter(endpoint -> !endpoint.isPublicPath()).toList();

		// 경로를 하나도 못 찾아서 아무것도 확인하지 않고 통과하는 일을 막는다(작성 시점에 19개)
		assertThat(protectedEndpoints).hasSizeGreaterThanOrEqualTo(19);
		for (Endpoint endpoint : protectedEndpoints) {
			mockMvc.perform(request(HttpMethod.valueOf(endpoint.method()), endpoint.path()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		}
	}

	@Test
	void 공개_경로가_아닌_모든_엔드포인트는_위조된_토큰이면_401_TOKEN_INVALID다() throws Exception {
		List<Endpoint> protectedEndpoints = endpoints().stream().filter(endpoint -> !endpoint.isPublicPath()).toList();

		assertThat(protectedEndpoints).hasSizeGreaterThanOrEqualTo(19);
		for (Endpoint endpoint : protectedEndpoints) {
			mockMvc.perform(request(HttpMethod.valueOf(endpoint.method()), endpoint.path())
					.header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		}
	}

	@Test
	void 인증_없이_열려_있는_엔드포인트는_허용_목록과_정확히_같다() {
		Set<String> actual = new TreeSet<>();
		for (Endpoint endpoint : endpoints()) {
			if (endpoint.isPublicPath()) {
				actual.add(endpoint.label());
			}
		}

		assertThat(actual).containsExactlyInAnyOrderElementsOf(EXPECTED_PUBLIC);
	}
}
