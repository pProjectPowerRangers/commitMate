package com.commitmate.backend.auth;

import com.commitmate.backend.auth.dto.LoginRequest;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 방금 가입한 "서로 다른" 회원들이 동시에 처음 로그인해도 모두 성공해야 한다.
 * 같은 회원의 동시 로그인은 RefreshConcurrencyTest가 확인한다.
 *
 * @Transactional을 붙이지 않는다: 스레드마다 트랜잭션이 따로 있어야 데드락을 재현할 수 있다.
 */
@SpringBootTest
class FirstLoginDeadlockTest {

    private static final int USERS = 4;
    private static final int ROUNDS = 10; // 타이밍에 따라 안 날 수도 있어서 여러 판 돌린다
    private static final String PASSWORD = "abcd1234";

    @Autowired
    AuthService authService;
    @Autowired
    UserRepository userRepository;
    @Autowired
    RefreshTokenRepository refreshTokenRepository;
    @Autowired
    PasswordEncoder passwordEncoder;

    private final List<User> createdUsers = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        // 재발급권 → 회원 순서로 지운다 (재발급권이 회원을 참조하니까)
        for (User user : createdUsers) {
            refreshTokenRepository.findByUser_Id(user.getId()).ifPresent(refreshTokenRepository::delete);
            userRepository.deleteById(user.getId());
        }
    }

    @Test
    void 서로_다른_회원의_첫_로그인이_동시에_와도_모두_성공한다() throws Exception {
        String encodedPassword = passwordEncoder.encode(PASSWORD);
        Map<String, Integer> results = new TreeMap<>(); // 결과 이름 → 개수

        for (int round = 0; round < ROUNDS; round++) {
            // 매 판 새 회원을 만든다 (재발급권 행이 없어야 "첫 로그인"이다)
            List<String> emails = new ArrayList<>();
            for (int i = 0; i < USERS; i++) {
                String email = "deadlock" + System.nanoTime() + "@test.com";
                createdUsers.add(userRepository.save(new User(email, encodedPassword, "현서")));
                emails.add(email);
            }

            for (String result : loginAtOnce(emails)) {
                results.merge(result, 1, Integer::sum);
            }
        }

        System.out.println("[첫 로그인] 요청 " + (USERS * ROUNDS) + "개, 결과 " + results);
        assertThat(results).containsOnlyKeys("OK");
    }

    /** 모든 회원이 동시에 로그인한다. 성공은 "OK", 실패는 예외 이름으로 돌려준다 */
    private List<String> loginAtOnce(List<String> emails) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(emails.size());
        CountDownLatch start = new CountDownLatch(1); // 출발 신호
        List<Future<String>> futures = new ArrayList<>();

        for (String email : emails) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    authService.login(new LoginRequest(email, PASSWORD));
                    return "OK";
                } catch (Exception e) {
                    return e.getClass().getSimpleName();
                }
            }));
        }
        start.countDown();

        List<String> results = new ArrayList<>();
        for (Future<String> future : futures) {
            results.add(future.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return results;
    }
}