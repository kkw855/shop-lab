package com.shoplab.common

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.net.InetAddress

/**
 * 모든 HTTP 응답에 처리 인스턴스(Pod) 식별 헤더 `X-Served-By`를 부여합니다.
 * - Step 1: Pod 재생성 후 새 Pod로 요청이 넘어갔는지 확인
 * - Step 3: 다중 Pod 스케일아웃 시 로드밸런싱 분산 확인
 */
@Component
class ServedByHeaderFilter : OncePerRequestFilter() {

    private val instanceId: String =
        System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
            ?: runCatching { InetAddress.getLocalHost().hostName }.getOrDefault("local")

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        response.setHeader("X-Served-By", instanceId)
        filterChain.doFilter(request, response)
    }
}
