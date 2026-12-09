package com.commitmate.backend.auth;

import com.commitmate.backend.auth.dto.LoginRequest;
import com.commitmate.backend.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
// ⚠️ @AutoConfigureMockMvc import는 AuthApiTest에 있는 줄을 그대로 복사해 (Spring Boot 4에서 위치가 바뀜)

/**
 * 같은 재발급권으로 두 요청이 "동시에" 오면 하나만 성공해야 한다.
 *
 * @Transactional을 붙이지 않는다: 붙이면 모든 게 한 트랜잭션이라 동시 상황을 만들 수 없다.
 * 대신 직접 만든 데이터는 @AfterEach에서 지운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RefreshConcurrencyTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    AuthService authService;
    @Autowired
    UserRepository userRepository;
    @Autowired
    RefreshTokenRepository refreshTokenRepository;

    // 테스트마다 다른 이메일 (DB에 남은 데이터와 겹치지 않게)
    private final String email = "race" + System.nanoTime() + "@test.com";

    @AfterEach
    void cleanUp() {
        // 재발급권 → 회원 순서로 지운다 (재발급권이 회원을 참조하니까)
        userRepository.findByEmail(email).ifPresent(user -> {
            refreshTokenRepository.findByUser_Id(user.getId()).ifPresent(refreshTokenRepository::delete);
            userRepository.delete(user);
        });
    }

    @Test
    void 같은_재발급권으로_동시에_재발급하면_하나만_성공한다() throws Exception {
        // 1) 가입 + 로그인 → 재발급권 받기 (가입 JSON은 AuthApiTest와 똑같이)
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"abcd1234\",\"name\":\"현서\"}"))
                .andExpect(status().isCreated());
        String setCookie = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"abcd1234\"}"))
                .andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);
        String token = setCookie.split(";")[0].substring("refreshToken=".length());

        // 2) 스레드 2개가 "출발 신호"를 기다렸다가 동시에 refresh 호출
        int threads = 2;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);   // 출발 신호
        CountDownLatch done = new CountDownLatch(threads); // 다 끝났는지
        AtomicInteger success = new AtomicInteger();      // 여러 스레드가 같이 더해도 안전한 숫자
        AtomicInteger fail = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await();            // 신호 올 때까지 대기
                    authService.refresh(token);
                    success.incrementAndGet();
                } catch (AuthException e) {
                    fail.incrementAndGet();   // AUTH_004
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();                     // 동시에 출발!
        done.await(10, TimeUnit.SECONDS);
        pool.shutdown();

        // 3) 하나만 성공, 하나는 실패
        assertThat(success.get()).isEqualTo(1);
        assertThat(fail.get()).isEqualTo(1);
    }

    @Test
    void 첫_로그인이_동시에_와도_둘_다_성공하고_재발급권은_1개다() throws Exception {
        // 가입만 한다 (로그인 X → 아직 재발급권 행이 없는 상태)
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"abcd1234\",\"name\":\"현서\"}"))
                .andExpect(status().isCreated());

        int threads = 2;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger success = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    authService.login(new LoginRequest(email, "abcd1234"));
                    success.incrementAndGet();
                } catch (Exception e) {
                    // 고치기 전에는 여기로 온다 (unique 위반)
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        done.await(10, TimeUnit.SECONDS);
        pool.shutdown();

        // 둘 다 로그인 성공, 재발급권 행은 1개 (findByUser_Id가 2개면 예외가 나서 테스트 실패)
        assertThat(success.get()).isEqualTo(2);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        assertThat(refreshTokenRepository.findByUser_Id(userId)).isPresent();
    }
}